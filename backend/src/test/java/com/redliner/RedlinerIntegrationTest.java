package com.redliner;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class RedlinerIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres")
    ).withDatabaseName("redliner_test").withUsername("test").withPassword("test");

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Test
    void fullAuthUploadCompareExportAndIsolationFlow() throws Exception {
        // 1. Register User A
        MvcResult regA = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"alice@example.com","password":"Password123!","displayName":"Alice"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String tokenA = objectMapper.readTree(regA.getResponse().getContentAsString()).get("accessToken").asText();

        // 2. Register User B (to verify tenant isolation)
        MvcResult regB = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"bob@example.com","password":"Password123!","displayName":"Bob"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String tokenB = objectMapper.readTree(regB.getResponse().getContentAsString()).get("accessToken").asText();

        // 3. Unauthenticated request blocked
        mockMvc.perform(get("/api/agreements")).andExpect(status().isUnauthorized());

        // 4. Create agreement as Alice
        MvcResult agrRes = mockMvc.perform(post("/api/agreements")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Test Lease","docType":"LEASE"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String agreementId = objectMapper.readTree(agrRes.getResponse().getContentAsString()).get("id").asText();

        // 5. Bob cannot access Alice's agreement
        mockMvc.perform(get("/api/agreements/" + agreementId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        // 6. Upload v1 & v2
        String v1Text = """
                1. Monthly Rent: Tenant pays $2,000 per month.
                2. Notice Period: Either party may decline renewal with 30 days notice.
                3. Maintenance: Landlord shall maintain heating and plumbing systems.
                """;
        String v2Text = """
                1. Monthly Rent: Tenant pays $2,400 per month.
                2. Notice Period: Either party may decline renewal with 60 days notice.
                3. Maintenance: Landlord shall maintain heating and plumbing systems.
                4. Arbitration: Disputes shall be resolved through binding arbitration and class action waiver.
                """;

        MvcResult v1Res = mockMvc.perform(multipart("/api/agreements/" + agreementId + "/versions")
                        .file(new MockMultipartFile("file", "lease-v1.txt", "text/plain", v1Text.getBytes(StandardCharsets.UTF_8)))
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.extractionStatus").value("EXTRACTED"))
                .andReturn();
        String v1Id = objectMapper.readTree(v1Res.getResponse().getContentAsString()).get("id").asText();

        MvcResult v2Res = mockMvc.perform(multipart("/api/agreements/" + agreementId + "/versions")
                        .file(new MockMultipartFile("file", "lease-v2.txt", "text/plain", v2Text.getBytes(StandardCharsets.UTF_8)))
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.extractionStatus").value("EXTRACTED"))
                .andReturn();
        String v2Id = objectMapper.readTree(v2Res.getResponse().getContentAsString()).get("id").asText();

        // 7. Start async comparison
        MvcResult runStart = mockMvc.perform(post("/api/comparisons")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"baseVersionId\":\"" + v1Id + "\",\"targetVersionId\":\"" + v2Id + "\"}"))
                .andExpect(status().isAccepted())
                .andReturn();
        String runId = objectMapper.readTree(runStart.getResponse().getContentAsString()).get("id").asText();

        // Poll until completed (runs very fast in mock profile)
        JsonNode runNode = null;
        for (int i = 0; i < 40; i++) {
            MvcResult poll = mockMvc.perform(get("/api/comparisons/" + runId)
                            .header("Authorization", "Bearer " + tokenA))
                    .andExpect(status().isOk())
                    .andReturn();
            runNode = objectMapper.readTree(poll.getResponse().getContentAsString());
            String status = runNode.get("status").asText();
            if ("COMPLETED".equals(status) || "FAILED".equals(status)) {
                break;
            }
            Thread.sleep(150);
        }
        assertThat(runNode).isNotNull();
        assertThat(runNode.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(runNode.get("overallRisk").asText()).isEqualTo("CRITICAL");
        assertThat(runNode.get("stats").get("unchanged").asInt()).isEqualTo(1);

        // 8. Fetch diffs and verify Bob is blocked
        mockMvc.perform(get("/api/comparisons/" + runId + "/diffs")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        MvcResult diffsRes = mockMvc.perform(get("/api/comparisons/" + runId + "/diffs?hideCosmetic=true")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode diffs = objectMapper.readTree(diffsRes.getResponse().getContentAsString());
        assertThat(diffs.size()).isEqualTo(3);

        // 9. Generate pushback email
        MvcResult emailRes = mockMvc.perform(post("/api/comparisons/" + runId + "/pushback-email")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"diffIds\":[],\"tone\":\"COLLABORATIVE\"}"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(objectMapper.readTree(emailRes.getResponse().getContentAsString()).get("email").asText())
                .contains("Clarification Request");

        // 10. Export PDF report
        MvcResult pdfRes = mockMvc.perform(get("/api/comparisons/" + runId + "/export/pdf")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", MediaType.APPLICATION_PDF_VALUE))
                .andReturn();
        byte[] pdfBytes = pdfRes.getResponse().getContentAsByteArray();
        assertThat(pdfBytes.length).isGreaterThan(1000);
        assertThat(new String(pdfBytes, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");
    }
}
