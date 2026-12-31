package com.traveldna.backend.controller;
import com.traveldna.backend.model.AttachmentResponse;
import com.traveldna.backend.service.AttachmentService;
import java.nio.charset.StandardCharsets;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
@RestController @RequiredArgsConstructor
@RequestMapping("/api/trips/{trip}/activities/{activity}/attachments")
public class AttachmentController {
    private final AttachmentService service;
    @GetMapping List<AttachmentResponse> list(@PathVariable UUID trip,@PathVariable UUID activity) { return service.list(trip,activity); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    AttachmentResponse upload(@PathVariable UUID trip,@PathVariable UUID activity,@RequestParam("file") MultipartFile file) { return service.upload(trip,activity,file); }
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID trip,@PathVariable UUID activity,@PathVariable UUID id) { service.delete(trip,activity,id); }
    @GetMapping("/{id}/content")
    ResponseEntity<byte[]> download(@PathVariable UUID trip,@PathVariable UUID activity,@PathVariable UUID id) {
        var file=service.download(trip,activity,id); var meta=file.metadata();
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(meta.mediaType())).contentLength(meta.byteSize())
            .cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff")
            .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(meta.filename(),StandardCharsets.UTF_8).build().toString()).body(file.data());
    }
}
