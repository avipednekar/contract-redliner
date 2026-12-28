package com.redliner.comparison;

import com.redliner.analysis.AnalysisModels;
import com.redliner.auth.CurrentUser;
import com.redliner.diff.DiffModels;
import com.redliner.export.PdfReportService;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/comparisons")
public class ComparisonController {

    private final ComparisonService comparisonService;
    private final PdfReportService pdfReportService;
    private final CurrentUser currentUser;

    public ComparisonController(
            ComparisonService comparisonService,
            PdfReportService pdfReportService,
            CurrentUser currentUser
    ) {
        this.comparisonService = comparisonService;
        this.pdfReportService = pdfReportService;
        this.currentUser = currentUser;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ComparisonDtos.ComparisonRunResponse start(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody ComparisonDtos.StartComparisonRequest request
    ) {
        return comparisonService.start(currentUser.requireUserId(jwt), request);
    }

    @GetMapping
    public List<ComparisonDtos.ComparisonRunResponse> list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) UUID agreementId
    ) {
        return comparisonService.listRuns(currentUser.requireUserId(jwt), agreementId);
    }

    @GetMapping("/{runId}")
    public ComparisonDtos.ComparisonRunResponse get(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID runId
    ) {
        return comparisonService.getRun(currentUser.requireUserId(jwt), runId);
    }

    @GetMapping(value = "/{runId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID runId
    ) {
        return comparisonService.subscribe(currentUser.requireUserId(jwt), runId);
    }

    @GetMapping("/{runId}/diffs")
    public List<ComparisonDtos.ClauseDiffResponse> diffs(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID runId,
            @RequestParam(required = false) AnalysisModels.Severity minSeverity,
            @RequestParam(defaultValue = "true") boolean hideCosmetic,
            @RequestParam(required = false) AnalysisModels.Category category,
            @RequestParam(required = false) DiffModels.ChangeType changeType,
            @RequestParam(required = false) String search
    ) {
        return comparisonService.listDiffs(
                currentUser.requireUserId(jwt), runId, minSeverity, hideCosmetic, category, changeType, search
        );
    }

    @PostMapping("/{runId}/pushback-email")
    public ComparisonDtos.PushbackEmailResponse pushbackEmail(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID runId,
            @RequestBody(required = false) ComparisonDtos.PushbackEmailRequest request
    ) {
        ComparisonDtos.PushbackEmailRequest safeReq = request == null
                ? new ComparisonDtos.PushbackEmailRequest(List.of(), AnalysisModels.EmailTone.COLLABORATIVE)
                : request;
        return comparisonService.generatePushbackEmail(currentUser.requireUserId(jwt), runId, safeReq);
    }

    @GetMapping(value = "/{runId}/export/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> exportPdf(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID runId
    ) {
        UUID userId = currentUser.requireUserId(jwt);
        ComparisonDtos.ComparisonRunResponse run = comparisonService.getRun(userId, runId);
        List<ComparisonDtos.ClauseDiffResponse> diffs = comparisonService.listDiffs(
                userId, runId, null, true, null, null, null
        );
        byte[] pdf = pdfReportService.generateReport(run, diffs);

        String safeName = run.agreementTitle().replaceAll("[^a-zA-Z0-9-_]", "_").toLowerCase();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("redline-" + safeName + "-v" + run.baseVersionNumber() + "-to-v" + run.targetVersionNumber() + ".pdf")
                .build());
        return new ResponseEntity<>(pdf, headers, HttpStatus.OK);
    }
}
