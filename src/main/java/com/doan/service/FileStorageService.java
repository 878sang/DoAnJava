package com.doan.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

@Service
public class FileStorageService {

    private final Path uploadRoot;

    public FileStorageService(@Value("${app.upload.dir:uploads}") String uploadDir) {
        this.uploadRoot = Paths.get(uploadDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.uploadRoot);
        } catch (IOException e) {
            throw new IllegalStateException("Could not initialize upload directory", e);
        }
    }

    public String store(MultipartFile file, String subFolder) {
        if (file == null || file.isEmpty()) return null;
        try {
            String original = file.getOriginalFilename() != null ? file.getOriginalFilename() : "file";
            String cleanName = original.replaceAll("[^a-zA-Z0-9._-]", "_");
            String fileName = UUID.randomUUID().toString().substring(0, 8) + "_" + cleanName;

            Path targetDir = (subFolder != null && !subFolder.isBlank())
                    ? uploadRoot.resolve(subFolder)
                    : uploadRoot;
            Files.createDirectories(targetDir);

            Path targetFile = targetDir.resolve(fileName);
            Files.copy(file.getInputStream(), targetFile, StandardCopyOption.REPLACE_EXISTING);

            return (subFolder != null && !subFolder.isBlank())
                    ? "/uploads/" + subFolder + "/" + fileName
                    : "/uploads/" + fileName;
        } catch (IOException e) {
            throw new RuntimeException("Lỗi lưu tệp tải lên: " + e.getMessage(), e);
        }
    }

    public String detectFileType(String fileName) {
        if (fileName == null) return "FILE";
        String lower = fileName.toLowerCase();
        if (lower.endsWith(".pdf")) return "PDF";
        if (lower.endsWith(".doc") || lower.endsWith(".docx")) return "WORD";
        if (lower.endsWith(".xls") || lower.endsWith(".xlsx")) return "EXCEL";
        if (lower.endsWith(".ppt") || lower.endsWith(".pptx")) return "SLIDE";
        if (lower.endsWith(".mp4") || lower.endsWith(".webm")) return "VIDEO";
        return "FILE";
    }

    public void delete(String fileUrl) {
        if (fileUrl == null || !fileUrl.startsWith("/uploads/")) return;
        try {
            Path target = uploadRoot.resolve(fileUrl.substring("/uploads/".length())).normalize();
            if (target.startsWith(uploadRoot)) Files.deleteIfExists(target);
        } catch (IOException ignored) {
            // không xóa được file thì bỏ qua, bản ghi trong DB vẫn được xóa
        }
    }
}
