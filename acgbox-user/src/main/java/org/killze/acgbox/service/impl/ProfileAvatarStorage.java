package org.killze.acgbox.service.impl;

import com.qcloud.cos.COSClient;
import com.qcloud.cos.exception.CosClientException;
import com.qcloud.cos.exception.CosServiceException;
import com.qcloud.cos.model.ObjectMetadata;
import com.qcloud.cos.model.PutObjectRequest;
import lombok.extern.slf4j.Slf4j;
import org.killze.acgbox.config.CosStorageProperties;
import org.killze.acgbox.exception.BusinessException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Locale;
import java.util.UUID;

/** 本人头像使用公共 COS 客户端，尺寸、格式和目录规则不影响作品封面。 */
@Component
@Slf4j
public class ProfileAvatarStorage {
    private static final int MAX_SIZE = 2 * 1024 * 1024;
    private static final int SIDE = 512;

    private final CosStorageProperties properties;
    private final ObjectProvider<COSClient> clients;

    public ProfileAvatarStorage(CosStorageProperties properties, ObjectProvider<COSClient> clients) {
        this.properties = properties;
        this.clients = clients;
    }

    /** 重新编码通过校验的图片，不保留原文件名、客户端类型或 EXIF 等附加内容。 */
    public UploadedAvatar upload(MultipartFile file) {
        if (!properties.isEnabled()) throw new BusinessException("头像上传功能未启用");
        if (file.isEmpty()) throw new BusinessException("请选择非空头像图片");
        if (file.getSize() > MAX_SIZE) throw new MaxUploadSizeExceededException(MAX_SIZE);
        Image image = readImage(file);
        String key = "avatar/" + UUID.randomUUID().toString().replace("-", "") + "." + image.suffix();
        var uploaded = new UploadedAvatar(key, properties.getPublicBaseUrl() + "/" + key);
        var metadata = new ObjectMetadata();
        metadata.setContentLength(image.bytes().length);
        metadata.setContentType(image.contentType());
        metadata.setCacheControl("public, max-age=31536000, immutable");
        try {
            var result = clients.getObject().putObject(new PutObjectRequest(properties.getBucket(), key,
                    new ByteArrayInputStream(image.bytes()), metadata));
            if (result != null && result.getETag() != null && !result.getETag().isBlank()) return uploaded;
        } catch (CosServiceException e) {
            log.warn("COS 头像上传失败，状态码：{}", e.getStatusCode());
        } catch (CosClientException e) {
            log.warn("COS 头像上传失败，异常类型：{}", e.getClass().getSimpleName());
        }
        // 超时或回执异常时对象可能已写入，仅清理本次生成的随机路径。
        removeFailedUpload(uploaded);
        throw new BusinessException("头像上传失败，请稍后重试");
    }

    /** 只接收本服务刚生成的对象键，不从历史 URL 推导删除路径。 */
    public void removeFailedUpload(UploadedAvatar avatar) {
        try {
            clients.getObject().deleteObject(properties.getBucket(), avatar.key());
        } catch (RuntimeException e) {
            log.warn("未保存的头像清理失败，异常类型：{}", e.getClass().getSimpleName());
        }
    }

    private Image readImage(MultipartFile file) {
        byte[] original;
        try (var stream = file.getInputStream()) {
            original = stream.readNBytes(MAX_SIZE + 1);
        } catch (IOException e) {
            throw new BusinessException("读取头像文件失败");
        }
        if (original.length > MAX_SIZE) throw new MaxUploadSizeExceededException(MAX_SIZE);
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(original))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new BusinessException("头像仅支持有效的 PNG 或 JPEG");
            var reader = readers.next();
            try {
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!format.equals("png") && !format.equals("jpeg")) {
                    throw new BusinessException("头像仅支持有效的 PNG 或 JPEG");
                }
                reader.setInput(input, true, true);
                if (reader.getWidth(0) != SIDE || reader.getHeight(0) != SIDE) {
                    throw new BusinessException("头像尺寸必须为 512 × 512 像素");
                }
                boolean[] damaged = {false};
                reader.addIIOReadWarningListener((source, warning) -> damaged[0] = true);
                var decoded = reader.read(0);
                try {
                    var output = new ByteArrayOutputStream();
                    if (damaged[0] || !ImageIO.write(decoded, format, output)) {
                        throw new BusinessException("头像内容损坏，无法完整解码");
                    }
                    return new Image(output.toByteArray(), format.equals("jpeg") ? "jpg" : "png", "image/" + format);
                } finally {
                    decoded.flush();
                }
            } finally {
                reader.dispose();
            }
        } catch (IOException | IllegalArgumentException e) {
            throw new BusinessException("头像内容损坏，无法完整解码");
        }
    }

    /** 由服务端生成的 COS 键与可公开访问的 URL。 */
    public record UploadedAvatar(String key, String url) { }

    private record Image(byte[] bytes, String suffix, String contentType) { }
}
