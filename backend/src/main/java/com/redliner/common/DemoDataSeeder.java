package com.redliner.common;

import com.redliner.agreement.Agreement;
import com.redliner.agreement.AgreementDtos;
import com.redliner.agreement.AgreementRepository;
import com.redliner.agreement.AgreementService;
import com.redliner.agreement.DocType;
import com.redliner.agreement.DocumentVersion;
import com.redliner.agreement.DocumentVersionRepository;
import com.redliner.auth.AuthDtos;
import com.redliner.auth.AuthService;
import com.redliner.auth.User;
import com.redliner.auth.UserRepository;
import com.redliner.comparison.ComparisonPipelineService;
import com.redliner.comparison.ComparisonRun;
import com.redliner.comparison.ComparisonService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Component
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final AppProperties props;
    private final UserRepository userRepository;
    private final AuthService authService;
    private final AgreementRepository agreementRepository;
    private final AgreementService agreementService;
    private final DocumentVersionRepository versionRepository;
    private final ComparisonService comparisonService;
    private final ComparisonPipelineService pipelineService;

    public DemoDataSeeder(
            AppProperties props,
            UserRepository userRepository,
            AuthService authService,
            AgreementRepository agreementRepository,
            AgreementService agreementService,
            DocumentVersionRepository versionRepository,
            ComparisonService comparisonService,
            ComparisonPipelineService pipelineService
    ) {
        this.props = props;
        this.userRepository = userRepository;
        this.authService = authService;
        this.agreementRepository = agreementRepository;
        this.agreementService = agreementService;
        this.versionRepository = versionRepository;
        this.comparisonService = comparisonService;
        this.pipelineService = pipelineService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!props.demo().seedEnabled()) {
            return;
        }
        try {
            User demoUser = userRepository.findByEmailIgnoreCase(props.demo().email()).orElse(null);
            if (demoUser == null) {
                AuthDtos.AuthResponse created = authService.register(new AuthDtos.RegisterRequest(
                        props.demo().email(),
                        props.demo().password(),
                        props.demo().displayName()
                ));
                demoUser = userRepository.findById(created.user().id()).orElseThrow();
                log.info("Seeded demo user: {}", demoUser.getEmail());
            }

            if (!agreementRepository.findByOwnerIdOrderByCreatedAtDesc(demoUser.getId()).isEmpty()) {
                return;
            }

            seedSampleComparison(
                    demoUser.getId(),
                    "Oak Street Apartment Lease (Sample)",
                    DocType.LEASE,
                    "apartment-lease-v1.txt",
                    "apartment-lease-v2.txt"
            );
            seedSampleComparison(
                    demoUser.getId(),
                    "CloudOps SaaS DPA (Sample)",
                    DocType.SAAS_TOS,
                    "saas-dpa-v1.txt",
                    "saas-dpa-v2.txt"
            );
            log.info("Demo agreements and sample comparison runs seeded successfully.");
        } catch (Exception e) {
            log.warn("Demo seeding skipped or failed: {}", e.getMessage());
        }
    }

    private void seedSampleComparison(UUID ownerId, String title, DocType docType, String v1File, String v2File) throws Exception {
        byte[] v1Bytes = new ClassPathResource("samples/" + v1File).getContentAsByteArray();
        byte[] v2Bytes = new ClassPathResource("samples/" + v2File).getContentAsByteArray();

        AgreementDtos.AgreementResponse created = agreementService.create(
                ownerId, new AgreementDtos.CreateAgreementRequest(title, docType)
        );
        Agreement agreement = agreementRepository.findById(created.id()).orElseThrow();

        AgreementDtos.VersionResponse v1Resp = agreementService.saveVersionFromBytes(agreement, v1File, "txt", v1Bytes);
        AgreementDtos.VersionResponse v2Resp = agreementService.saveVersionFromBytes(agreement, v2File, "txt", v2Bytes);

        DocumentVersion v1 = versionRepository.findById(v1Resp.id()).orElseThrow();
        DocumentVersion v2 = versionRepository.findById(v2Resp.id()).orElseThrow();

        ComparisonRun run = comparisonService.createRunEntity(agreement, ownerId, v1, v2);
        pipelineService.executeSync(run.getId());
    }
}
