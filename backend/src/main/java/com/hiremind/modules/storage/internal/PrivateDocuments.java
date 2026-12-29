package com.hiremind.modules.storage.internal;

import com.hiremind.modules.storage.api.VerificationFiles;
import io.minio.*;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@Profile("!worker")
@Transactional(propagation=Propagation.MANDATORY)
class PrivateDocuments implements VerificationFiles {
    private static final String BUCKET="hiremind-private";
    private static final int LIMIT=5*1024*1024;
    private final JdbcTemplate db;
    private final MinioClient client;

    PrivateDocuments(JdbcTemplate db, @Value("${MINIO_ENDPOINT:http://localhost:9000}") String endpoint,
                     @Value("${MINIO_APP_PASSWORD:}") String password) {
        this.db=db;
        client=password.isBlank() ? null : MinioClient.builder().endpoint(endpoint).region("us-east-1")
            .credentials("hm-verification",password).build();
    }

    private String checksum(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private ResponseStatusException unavailable(Exception e) {
        LoggerFactory.getLogger(getClass()).warn("private.storage.failed type={}",e.getClass().getSimpleName());
        return new ResponseStatusException(SERVICE_UNAVAILABLE,"Kho tài liệu tạm thời không khả dụng.");
    }

    public UUID attach(UUID owner, MultipartFile file) {
        String key="verification/"+UUID.randomUUID();
        try {
            if (file.getSize()>LIMIT || !"application/pdf".equals(file.getContentType()))
                throw new ResponseStatusException(UNPROCESSABLE_CONTENT,"Chọn PDF tối đa 5 MB.");
            byte[] bytes=file.getBytes();
            String content=new String(bytes,StandardCharsets.ISO_8859_1);
            if (!content.startsWith("%PDF-") || !content.stripTrailing().endsWith("%%EOF"))
                throw new ResponseStatusException(UNPROCESSABLE_CONTENT,"Tệp PDF không hợp lệ.");
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                public void afterCompletion(int status) {
                    if (status==STATUS_ROLLED_BACK && client!=null) {
                        try { client.removeObject(RemoveObjectArgs.builder().bucket(BUCKET).object(key).build()); }
                        catch (Exception ex) { LoggerFactory.getLogger(getClass()).warn("private.storage.cleanup.failed"); }
                    }
                }
            });
            client.putObject(PutObjectArgs.builder().bucket(BUCKET).object(key)
                .stream(new ByteArrayInputStream(bytes),bytes.length,-1).contentType("application/pdf").build());
            return db.queryForObject("""
                INSERT INTO files(owner_id,object_key,media_type,byte_size,checksum,purpose,state)
                VALUES (?,?,'application/pdf',?,?,'VERIFICATION','READY') RETURNING id
                """,UUID.class,owner,key,bytes.length,checksum(bytes));
        } catch (ResponseStatusException e) { throw e; }
        catch (Exception e) { throw unavailable(e); }
    }

    public byte[] read(UUID fileId) {
        var rows=db.queryForList("""
            SELECT object_key,checksum FROM files WHERE id=? AND state='READY'
            AND purpose='VERIFICATION' AND deleted_at IS NULL AND byte_size<=? FOR SHARE
            """,fileId,LIMIT);
        if (rows.isEmpty()) throw new ResponseStatusException(NOT_FOUND,"Tài liệu không khả dụng.");
        var file=rows.get(0);
        try (var stream=client.getObject(GetObjectArgs.builder().bucket(BUCKET)
                .object((String)file.get("object_key")).build())) {
            byte[] bytes=stream.readNBytes(LIMIT+1);
            if (bytes.length>LIMIT || !checksum(bytes).equals(file.get("checksum")))
                throw new IllegalStateException("Checksum mismatch");
            return bytes;
        } catch (Exception e) { throw unavailable(e); }
    }
}
