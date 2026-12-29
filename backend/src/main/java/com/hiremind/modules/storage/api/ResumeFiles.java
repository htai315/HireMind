package com.hiremind.modules.storage.api;

import java.util.UUID;
import org.springframework.web.multipart.MultipartFile;

public interface ResumeFiles {
    record Upload(String name,String media,byte[] bytes) {}
    Upload validate(MultipartFile file);
    UUID supplement(UUID user,Upload upload);
    UUID letter(UUID user,Upload upload);
    byte[] readLetter(UUID user,UUID file);
    byte[] readSupplement(UUID user,UUID file);
    UUID attach(UUID user,Upload upload);
    byte[] read(UUID user,UUID file);
    String previewDocx(byte[] bytes);
    UUID avatar(UUID user,MultipartFile file);
    byte[] avatar(UUID user,UUID id);
}
