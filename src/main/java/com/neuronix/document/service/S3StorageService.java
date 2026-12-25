package com.neuronix.document.service;

import com.neuronix.config.StorageProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

@Service
@RequiredArgsConstructor
public class S3StorageService {

    private final S3Client s3Client;
    private final StorageProperties properties;

    public void uploadFile(MultipartFile file, String objectKey, String contentType) {
        try (InputStream content = file.getInputStream()) {
            s3Client.putObject(
                    request -> request.bucket(properties.bucket()).key(objectKey).contentType(contentType),
                    RequestBody.fromInputStream(content, file.getSize()));
        } catch (IOException exception) {
            throw new UncheckedIOException("Failed to read uploaded file", exception);
        }
    }

    public byte[] downloadFile(String objectKey) {
        return s3Client.getObjectAsBytes(request -> request.bucket(properties.bucket()).key(objectKey)).asByteArray();
    }
}
