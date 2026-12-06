package io.github.ashokexplore.shiplens.scanning.api;

import io.github.ashokexplore.shiplens.scanning.application.ScanService;
import io.github.ashokexplore.shiplens.scanning.domain.RepositoryScan;
import io.github.ashokexplore.shiplens.scanning.domain.ScanStatus;
import io.github.ashokexplore.shiplens.scanning.domain.ScanType;
import io.github.ashokexplore.shiplens.shared.api.PageResponse;
import io.github.ashokexplore.shiplens.shared.api.Paging;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Instant;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Scans")
public class ScanController {

    private final ScanService scans;

    public ScanController(ScanService scans) {
        this.scans = scans;
    }

    public record StartScanRequest(@NotNull ScanType scanType) {
    }

    public record ScanResponse(Long id, Long repositoryId, ScanType scanType, ScanStatus status,
            String triggeredBy, Instant requestedAt, Instant startedAt, Instant completedAt,
            String baseCommitSha, String headCommitSha, int commitsScanned, int filesScanned,
            int branchesFound, int tagsFound, String errorMessage) {

        static ScanResponse from(RepositoryScan scan) {
            return new ScanResponse(scan.getId(), scan.getRepository().getId(), scan.getScanType(),
                    scan.getStatus(), scan.getTriggeredBy(), scan.getRequestedAt(), scan.getStartedAt(),
                    scan.getCompletedAt(), scan.getBaseCommitSha(), scan.getHeadCommitSha(),
                    scan.getCommitsScanned(), scan.getFilesScanned(), scan.getBranchesFound(),
                    scan.getTagsFound(), scan.getErrorMessage());
        }
    }

    @PostMapping("/repositories/{repositoryId}/scans")
    @Operation(summary = "Start a full or incremental scan; returns at once, the scan runs in the background")
    public ResponseEntity<ScanResponse> start(@PathVariable long repositoryId,
            @Valid @RequestBody StartScanRequest request) {
        RepositoryScan scan = scans.requestScan(repositoryId, request.scanType());
        return ResponseEntity.accepted()
                .location(URI.create("/api/v1/scans/" + scan.getId()))
                .body(ScanResponse.from(scan));
    }

    @GetMapping("/repositories/{repositoryId}/scans")
    @Operation(summary = "Scan history of a repository, newest first")
    public PageResponse<ScanResponse> history(@PathVariable long repositoryId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return PageResponse.of(scans.history(repositoryId,
                Paging.of(page, size, Sort.by(Sort.Direction.DESC, "requestedAt"))), ScanResponse::from);
    }

    @GetMapping("/scans/{scanId}")
    @Operation(summary = "Status and counts of one scan")
    public ScanResponse get(@PathVariable long scanId) {
        return ScanResponse.from(scans.get(scanId));
    }
}
