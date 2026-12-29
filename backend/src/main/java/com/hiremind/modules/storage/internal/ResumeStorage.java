package com.hiremind.modules.storage.internal;

import com.hiremind.modules.storage.api.ResumeFiles;
import io.minio.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.w3c.dom.Document;
import static org.springframework.http.HttpStatus.*;

@Service
class ResumeStorage implements ResumeFiles {
    static final String PDF="application/pdf";
    static final String WORD="application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    static final String BUCKET="hiremind-private";
    static final int MB=1024*1024;
    private final JdbcTemplate db;
    private final MinioClient client;

    ResumeStorage(JdbcTemplate db, @Value("${MINIO_ENDPOINT:http://localhost:9000}") String endpoint,
                  @Value("${MINIO_APP_PASSWORD:}") String writer,@Value("${MINIO_READER_PASSWORD:}") String reader) {
        this.db=db;
        String secret=reader.isBlank()?writer:reader;
        client=secret.isBlank()?null:MinioClient.builder().endpoint(endpoint).region("us-east-1")
            .credentials(reader.isBlank()?"hm-verification":"hm-reader",secret).build();
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(UNPROCESSABLE_CONTENT,"Tệp hỏng, bị khóa hoặc không đúng định dạng PDF/DOCX.");
    }

    private static Document xml(byte[] bytes) throws Exception {
        var factory=DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING,true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,"");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA,"");
        var builder=factory.newDocumentBuilder();
        builder.setErrorHandler(new org.xml.sax.helpers.DefaultHandler());
        return builder.parse(new ByteArrayInputStream(bytes));
    }

    public String previewDocx(byte[] bytes) {
        try (var zip=new ZipInputStream(new ByteArrayInputStream(bytes))) {
            Set<String> seen=new HashSet<>();
            int total=0;
            var preview=new StringBuilder();
            ZipEntry entry;
            while ((entry=zip.getNextEntry())!=null) {
                String name=entry.getName();
                if (!seen.add(name) || seen.size()>1000 || name.toLowerCase(Locale.ROOT).endsWith(".bin")
                        || name.contains("../")) throw invalid();
                int max=name.equals("word/document.xml")?5*MB:10*MB;
                byte[] body=zip.readNBytes(max+1);
                total+=body.length;
                if (body.length>max || total>40*MB) throw invalid();
                if (name.equals("[Content_Types].xml")) {
                    var types=xml(body).getElementsByTagNameNS("*","Override");
                    boolean valid=false;
                    for (int i=0;i<types.getLength();i++) {
                        var type=(org.w3c.dom.Element)types.item(i);
                        if (type.getAttribute("PartName").equals("/word/document.xml")
                                && type.getAttribute("ContentType").equals(WORD+".main+xml")) valid=true;
                    }
                    if (!valid) throw invalid();
                }
                if (name.equals("word/document.xml")) {
                    var doc=xml(body);
                    String ns="http://schemas.openxmlformats.org/wordprocessingml/2006/main";
                    if (!"document".equals(doc.getDocumentElement().getLocalName())
                            || doc.getElementsByTagNameNS(ns,"body").getLength()!=1) throw invalid();
                    var paragraphs=doc.getElementsByTagNameNS(ns,"p");
                    for (int i=0;i<paragraphs.getLength() && preview.length()<100000;i++)
                        preview.append(paragraphs.item(i).getTextContent()).append('\n');
                }
            }
            if (!seen.containsAll(List.of("word/document.xml","[Content_Types].xml","_rels/.rels"))) throw invalid();
            return preview.toString();
        } catch (Exception ex) { throw invalid(); }
    }

    public Upload validate(MultipartFile file) {
        if (file.isEmpty() || file.getSize()>10*MB)
            throw new ResponseStatusException(UNPROCESSABLE_CONTENT,"Chọn tệp có nội dung, tối đa 10 MB.");
        String name=Objects.toString(file.getOriginalFilename(),"").strip();
        if (name.length()>200 || name.contains("/") || name.contains("\\")
                || name.codePoints().anyMatch(Character::isISOControl)) throw invalid();
        boolean pdf=name.toLowerCase(Locale.ROOT).endsWith(".pdf");
        String media=pdf?PDF:WORD;
        if (!pdf && !name.toLowerCase(Locale.ROOT).endsWith(".docx")) throw invalid();
        if (!media.equals(file.getContentType()) && !"application/octet-stream".equals(file.getContentType()))
            throw invalid();
        try {
            byte[] bytes=file.getBytes();
            if (pdf) {
                if (bytes.length<5 || !new String(bytes,0,5,java.nio.charset.StandardCharsets.US_ASCII).equals("%PDF-"))
                    throw invalid();
                try (var doc=Loader.loadPDF(bytes)) {
                    if (doc.isEncrypted()) throw invalid();
                    if (doc.getNumberOfPages()<1 || doc.getNumberOfPages()>100)
                        throw new ResponseStatusException(UNPROCESSABLE_CONTENT,"PDF cần có từ 1 đến 100 trang.");
                }
            } else previewDocx(bytes);
            return new Upload(name,media,bytes);
        } catch (InvalidPasswordException ex) {
            throw new ResponseStatusException(UNPROCESSABLE_CONTENT,"Hãy bỏ mật khẩu của PDF trước khi tải lên.");
        } catch (ResponseStatusException ex) { throw ex; }
        catch (Exception ex) { throw invalid(); }
    }

    private String digest(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private ResponseStatusException unavailable() {
        return new ResponseStatusException(SERVICE_UNAVAILABLE,"Kho CV tạm thời không khả dụng.");
    }

    public UUID supplement(UUID user,Upload upload) {
        return put(user,upload,"SUPPLEMENT","supplements/");
    }

    public UUID letter(UUID user,Upload upload) {
        return put(user,upload,"OFFER","offers/");
    }

    public byte[] readLetter(UUID user,UUID file) {
        return get(user,file,"OFFER");
    }

    public byte[] readSupplement(UUID user,UUID file) {
        return get(user,file,"SUPPLEMENT");
    }

    public UUID attach(UUID user,Upload upload) {
        return put(user,upload,"RESUME","resumes/");
    }

    public UUID avatar(UUID user,MultipartFile file) {
        if (file.isEmpty() || file.getSize()>2*MB)
            throw new ResponseStatusException(UNPROCESSABLE_CONTENT,"Chọn ảnh tối đa 2 MB.");
        // Decode and re-encode to discard original metadata, including geolocation.
        try (var input=new javax.imageio.stream.MemoryCacheImageInputStream(file.getInputStream());
             var output=new ByteArrayOutputStream()) {
            var readers=javax.imageio.ImageIO.getImageReaders(input);
            var reader=readers.next();
            try {
                reader.setInput(input,true,true);
                if (!Set.of("png","jpeg").contains(reader.getFormatName().toLowerCase(Locale.ROOT))
                        || reader.getWidth(0)>4096 || reader.getHeight(0)>4096) throw new IOException();
                var image=reader.read(0);
                int size=Math.min(image.getWidth(),image.getHeight());
                int edge=Math.min(size,512);
                var square=new java.awt.image.BufferedImage(edge,edge,java.awt.image.BufferedImage.TYPE_INT_ARGB);
                var g=square.createGraphics();
                try {
                    g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    g.drawImage(image.getSubimage((image.getWidth()-size)/2,(image.getHeight()-size)/2,size,size),
                        0,0,edge,edge,null);
                } finally { g.dispose(); }
                javax.imageio.ImageIO.write(square,"png",output);
                return put(user,new Upload("avatar.png","image/png",output.toByteArray()),"PHOTO","avatars/");
            } finally {reader.dispose();}
        } catch (ResponseStatusException e) { throw e; }
        catch (Exception ex) {
            throw new ResponseStatusException(UNPROCESSABLE_CONTENT,"Chọn ảnh JPEG hoặc PNG, mỗi cạnh tối đa 4096 px.");
        }
    }

    private UUID put(UUID user,Upload upload,String purpose,String prefix) {
        String key=prefix+UUID.randomUUID();
        try {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                public void afterCompletion(int status) {
                    if (status==STATUS_ROLLED_BACK && client!=null) {
                        try { client.removeObject(RemoveObjectArgs.builder().bucket(BUCKET).object(key).build()); }
                        catch (Exception ex) { org.slf4j.LoggerFactory.getLogger(ResumeStorage.class).warn("resume.cleanup.failed"); }
                    }
                }
            });
            byte[] bytes=upload.bytes();
            client.putObject(PutObjectArgs.builder().bucket(BUCKET).object(key)
                .stream(new ByteArrayInputStream(bytes),bytes.length,-1).contentType(upload.media()).build());
            return db.queryForObject("""
                INSERT INTO files(owner_id,object_key,media_type,byte_size,checksum,purpose,state)
                VALUES (?,?,?,?,?,?,'READY') RETURNING id
                """,UUID.class,user,key,upload.media(),bytes.length,digest(bytes),purpose);
        } catch (Exception e) { throw unavailable(); }
    }

    public byte[] read(UUID user,UUID file) {
        return get(user,file,"RESUME");
    }

    public byte[] avatar(UUID user,UUID file) {
        return get(user,file,"PHOTO");
    }

    private byte[] get(UUID user,UUID file,String purpose) {
        var rows=db.queryForList("""
            SELECT object_key,checksum FROM files WHERE id=? AND owner_id=? AND purpose=?
            AND state='READY' AND deleted_at IS NULL AND byte_size<=10485760
            """,file,user,purpose);
        if (rows.isEmpty()) throw new ResponseStatusException(NOT_FOUND,"CV không khả dụng.");
        var item=rows.get(0);
        try (var stream=client.getObject(GetObjectArgs.builder().bucket(BUCKET)
                .object((String)item.get("object_key")).build())) {
            byte[] bytes=stream.readNBytes(10*MB+1);
            if (bytes.length>10*MB || !digest(bytes).equals(item.get("checksum"))) throw unavailable();
            return bytes;
        } catch (Exception e) { throw unavailable(); }
    }
}
