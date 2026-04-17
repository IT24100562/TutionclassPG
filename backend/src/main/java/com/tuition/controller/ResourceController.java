package com.tuition.controller;

import com.tuition.model.Resource;
import com.tuition.repository.ResourceRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/resources")
public class ResourceController {

    private static final long MAX_UPLOAD_BYTES = 50L * 1024L * 1024L; // 50MB
    private static final Map<Resource.ResourceType, Set<String>> ALLOWED_EXTENSIONS = Map.of(
            Resource.ResourceType.PDF, Set.of("pdf"),
            Resource.ResourceType.PPT, Set.of("ppt", "pptx"),
            Resource.ResourceType.DOC, Set.of("doc", "docx"),
            Resource.ResourceType.VIDEO, Set.of("mp4", "mov", "mkv", "avi", "webm"),
            Resource.ResourceType.MODEL_PAPER, Set.of("pdf", "doc", "docx", "ppt", "pptx"),
            Resource.ResourceType.OTHER, Set.of("pdf", "ppt", "pptx", "doc", "docx", "mp4", "mov", "mkv", "avi", "webm", "zip", "rar", "txt")
    );

    @Autowired private ResourceRepository resourceRepo;

    @Value("${file.upload.dir}")
    private String uploadDir;

    @GetMapping
    public List<Resource> getAll() { return resourceRepo.findAll(); }

    @GetMapping("/{id}")
    public ResponseEntity<Resource> getById(@PathVariable Long id) {
        return resourceRepo.findById(id).map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/batch/{batchId}")
    public List<Resource> getByBatch(@PathVariable Long batchId) {
        return resourceRepo.findByBatchesId(batchId);
    }

    @GetMapping("/type/{type}")
    public List<Resource> getByType(@PathVariable Resource.ResourceType type) {
        return resourceRepo.findByResourceType(type);
    }

    @PostMapping("/upload")
    public ResponseEntity<?> upload(
            @RequestParam("file")     MultipartFile file,
            @RequestParam("title")    String title,
            @RequestParam(value = "type", required = false) String type,
            @RequestParam(value = "fileType", required = false) String fileType,
            @RequestParam(value = "description", required = false) String description,
            @RequestParam(value = "restricted",  required = false) Boolean restricted,
            @RequestParam(value = "isRestricted", required = false) Boolean isRestricted) {

        if (file == null || file.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("message", "File is required"));
        }

        if (title == null || title.trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("message", "Title is required"));
        }

        if (file.getSize() > MAX_UPLOAD_BYTES) {
            return ResponseEntity.status(413).body(Map.of("message", "File is too large. Maximum allowed size is 50MB."));
        }

        String normalizedType = (type != null && !type.trim().isEmpty()) ? type : fileType;
        if (normalizedType == null || normalizedType.trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("message", "Type is required"));
        }

        Resource.ResourceType parsedType;
        try {
            parsedType = Resource.ResourceType.valueOf(normalizedType.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("message", "Invalid resource type"));
        }

        String originalName = file.getOriginalFilename();
        if (originalName == null || originalName.trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("message", "Invalid file name"));
        }

        String safeOriginalName = Paths.get(originalName).getFileName().toString();
        int dotIdx = safeOriginalName.lastIndexOf('.');
        if (dotIdx < 0 || dotIdx == safeOriginalName.length() - 1) {
            return ResponseEntity.badRequest().body(Map.of("message", "File extension is required"));
        }
        String extension = safeOriginalName.substring(dotIdx + 1).toLowerCase(Locale.ROOT);
        Set<String> allowedForType = ALLOWED_EXTENSIONS.getOrDefault(parsedType, Set.of());
        if (!allowedForType.contains(extension)) {
            return ResponseEntity.badRequest().body(Map.of("message", "File extension does not match selected type"));
        }

        boolean finalRestricted = Boolean.TRUE.equals(restricted) || Boolean.TRUE.equals(isRestricted);

        try {
            // Create upload directory
            Path dirPath = Paths.get(uploadDir);
            if (!Files.exists(dirPath)) Files.createDirectories(dirPath);

            String savedName    = UUID.randomUUID() + "_" + safeOriginalName;
            Path   filePath     = dirPath.resolve(savedName);
            Files.copy(file.getInputStream(), filePath, StandardCopyOption.REPLACE_EXISTING);

            Resource resource = new Resource();
            resource.setTitle(title);
            resource.setDescription(description);
            resource.setResourceType(parsedType);
            resource.setFileName(safeOriginalName);
            resource.setFilePath(filePath.toString());
            resource.setFileSize(file.getSize());
            resource.setIsRestricted(finalRestricted);
            resource.setCreatedAt(LocalDateTime.now());
            resource.setUpdatedAt(LocalDateTime.now());

            return ResponseEntity.ok(resourceRepo.save(resource));
        } catch (MaxUploadSizeExceededException e) {
            return ResponseEntity.status(413)
                    .body(Map.of("message", "File is too large. Maximum allowed size is 50MB."));
        } catch (IOException e) {
            return ResponseEntity.internalServerError()
                    .body(Map.of("message", "Upload failed: " + e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.internalServerError()
                    .body(Map.of("message", "Upload failed due to unexpected server error"));
        }
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, String>> handleMaxUploadSizeExceeded() {
        return ResponseEntity.status(413)
                .body(Map.of("message", "File is too large. Maximum allowed size is 50MB."));
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<?> download(@PathVariable Long id) {
        return resourceRepo.findById(id).map(r -> {
            File file = new File(r.getFilePath());
            if (!file.exists()) return ResponseEntity.notFound().<FileSystemResource>build();
            FileSystemResource fsr = new FileSystemResource(file);
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"" + r.getFileName() + "\"")
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .body(fsr);
        }).orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/{id}")
    public ResponseEntity<Resource> update(@PathVariable Long id, @RequestBody Resource updated) {
        return resourceRepo.findById(id).map(r -> {
            r.setTitle(updated.getTitle());
            r.setDescription(updated.getDescription());
            r.setIsRestricted(updated.getIsRestricted());
            r.setVersion(updated.getVersion());
            r.setUpdatedAt(LocalDateTime.now());
            return ResponseEntity.ok(resourceRepo.save(r));
        }).orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable Long id) {
        resourceRepo.findById(id).ifPresent(r -> {
            try { new File(r.getFilePath()).delete(); }
            catch (Exception ignored) {}
            resourceRepo.delete(r);
        });
        return ResponseEntity.ok(Map.of("message","Deleted"));
    }
}
