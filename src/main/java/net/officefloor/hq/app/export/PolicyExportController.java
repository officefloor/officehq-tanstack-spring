package net.officefloor.hq.app.export;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/policy-versions/export")
@Validated
public class PolicyExportController {

    private final PolicyExportService service;

    public PolicyExportController(PolicyExportService service) {
        this.service = service;
    }

    /** The sheet's policy versions as a CSV file download. */
    @GetMapping
    public ResponseEntity<byte[]> export(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        byte[] body = service.csv(sheet).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("policy.csv").build().toString())
                .body(body);
    }
}
