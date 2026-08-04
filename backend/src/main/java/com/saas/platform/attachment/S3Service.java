package com.saas.platform.attachment;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

@Service
public class S3Service {

    private final Path uploadPath = Paths.get("uploads");

    public S3Service() throws IOException {
        if (!Files.exists(uploadPath)) {
            Files.createDirectories(uploadPath);
        }
    }

    public String uploadFile(MultipartFile file, String tenantId) throws IOException {
        String key = tenantId + "/" + UUID.randomUUID() + "-" + file.getOriginalFilename();
        Path target = uploadPath.resolve(key);
        Files.createDirectories(target.getParent());
        Files.copy(file.getInputStream(), target);
        return key;
    }

    public String getUrl(String key) {
        return "/uploads/" + key;
    }
}
