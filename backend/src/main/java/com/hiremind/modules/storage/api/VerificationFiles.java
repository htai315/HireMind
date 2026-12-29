package com.hiremind.modules.storage.api;

import java.util.UUID;
import org.springframework.web.multipart.MultipartFile;

public interface VerificationFiles {
    UUID attach(UUID owner, MultipartFile file);
    byte[] read(UUID fileId);
}
