package com.redliner.agreement;

import com.redliner.auth.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/agreements")
public class AgreementController {

    private final AgreementService agreementService;
    private final CurrentUser currentUser;

    public AgreementController(AgreementService agreementService, CurrentUser currentUser) {
        this.agreementService = agreementService;
        this.currentUser = currentUser;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AgreementDtos.AgreementResponse create(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody AgreementDtos.CreateAgreementRequest request
    ) {
        return agreementService.create(currentUser.requireUserId(jwt), request);
    }

    @GetMapping
    public List<AgreementDtos.AgreementResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return agreementService.list(currentUser.requireUserId(jwt));
    }

    @GetMapping("/{id}")
    public AgreementDtos.AgreementResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return agreementService.get(currentUser.requireUserId(jwt), id);
    }

    @PatchMapping("/{id}")
    public AgreementDtos.AgreementResponse update(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody AgreementDtos.UpdateAgreementRequest request
    ) {
        return agreementService.update(currentUser.requireUserId(jwt), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        agreementService.delete(currentUser.requireUserId(jwt), id);
    }

    @PostMapping(value = "/{id}/versions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public AgreementDtos.VersionResponse uploadVersion(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @RequestPart("file") MultipartFile file
    ) {
        return agreementService.uploadVersion(currentUser.requireUserId(jwt), id, file);
    }

    @GetMapping("/{id}/versions")
    public List<AgreementDtos.VersionResponse> listVersions(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id
    ) {
        return agreementService.listVersions(currentUser.requireUserId(jwt), id);
    }

    @GetMapping("/{id}/versions/{versionId}/clauses")
    public List<AgreementDtos.ClauseResponse> listClauses(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @PathVariable UUID versionId
    ) {
        return agreementService.listClauses(currentUser.requireUserId(jwt), id, versionId);
    }
}
