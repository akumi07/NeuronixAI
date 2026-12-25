package com.neuronix.support;

import com.neuronix.document.storage.DocumentStorage;
import com.neuronix.exception.StorageUnavailableException;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class InMemoryStorage implements DocumentStorage {

    public final Map<String, byte[]> files = new ConcurrentHashMap<>();
    public volatile boolean failing;

    @Override
    public void store(String key, MultipartFile file, String contentType) {
        check();
        try {
            files.put(key, file.getBytes());
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    @Override
    public byte[] load(String key) {
        check();
        return files.get(key);
    }

    @Override
    public void delete(String key) {
        check();
        files.remove(key);
    }

    private void check() {
        if (failing) {
            throw new StorageUnavailableException(new IllegalStateException("storage is down"));
        }
    }
}
