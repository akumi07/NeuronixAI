package com.neuronix.document.service;

import com.neuronix.document.dto.DocumentResponse;
import com.neuronix.document.entity.Document;
import com.neuronix.document.repository.DocumentRepository;
import com.neuronix.exception.BadRequestException;
import com.neuronix.security.CurrentUserService;
import com.neuronix.user.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DocumentService {

    private static final String PDF_TYPE = "application/pdf";
    private static final byte[] PDF_SIGNATURE = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final int MAX_NAME_LENGTH = 255;

    private final DocumentRepository documentRepository;
    private final CurrentUserService currentUserService;
    private final S3StorageService s3StorageService;

    public DocumentResponse uploadDocument(MultipartFile file) {
        requirePdf(file);
        User user = currentUserService.getCurrentUser();

        // The name a user chose never becomes part of a storage path.
        String objectKey = "users/%d/documents/%s.pdf".formatted(user.getId(), UUID.randomUUID());
        s3StorageService.uploadFile(file, objectKey, PDF_TYPE);

        Document document = new Document();
        document.setUser(user);
        document.setFileName(cleanName(file.getOriginalFilename()));
        document.setFileType(PDF_TYPE);
        document.setFileSize(file.getSize());
        document.setStoragePath(objectKey);
        document.setStatus("UPLOADED");
        document.setCreatedAt(LocalDateTime.now());
        document.setUpdatedAt(document.getCreatedAt());
        return toResponse(documentRepository.save(document));
    }

    /** The declared type and extension come from the client, so the content decides. */
    private static void requirePdf(MultipartFile file) {
        if (file.isEmpty()) {
            throw new BadRequestException("File must not be empty");
        }
        try (InputStream content = file.getInputStream()) {
            if (!Arrays.equals(content.readNBytes(PDF_SIGNATURE.length), PDF_SIGNATURE)) {
                throw new BadRequestException("Only PDF files are supported");
            }
        } catch (IOException exception) {
            throw new BadRequestException("The file could not be read");
        }
    }

    /** Drops any folder part and control characters. */
    static String cleanName(String original) {
        String name = original == null ? "" : original
                .substring(Math.max(original.lastIndexOf('/'), original.lastIndexOf('\\')) + 1)
                .replaceAll("\\p{Cntrl}", "")
                .trim();
        if (name.isEmpty()) {
            return "document.pdf";
        }
        return name.length() > MAX_NAME_LENGTH ? name.substring(name.length() - MAX_NAME_LENGTH) : name;
    }

    private static DocumentResponse toResponse(Document document) {
        return DocumentResponse.builder()
                .id(document.getId())
                .fileName(document.getFileName())
                .fileType(document.getFileType())
                .fileSize(document.getFileSize())
                .status(document.getStatus())
                .createdAt(document.getCreatedAt())
                .updatedAt(document.getUpdatedAt())
                .build();
    }
}
