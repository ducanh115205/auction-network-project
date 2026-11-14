package com.javaweb.service;

import com.cloudinary.Cloudinary;
import com.javaweb.customExceptions.ImageUploadException;
import com.javaweb.model.response.ImageUploadResponse;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ImageUploadService {
    private static final long MAX_SIZE = 5L * 1024 * 1024;
    private final Cloudinary cloudinary;
    private final boolean configured;

    public ImageUploadService(Cloudinary cloudinary,
            @Value("${cloudinary.cloud-name:}") String name,
            @Value("${cloudinary.api-key:}") String key,
            @Value("${cloudinary.api-secret:}") String secret) {
        this.cloudinary = cloudinary;
        this.configured = !name.isBlank() && !key.isBlank() && !secret.isBlank();
    }

    public ImageUploadResponse upload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ImageUploadException(HttpStatus.BAD_REQUEST, "Vui lòng chọn một ảnh.");
        }
        if (file.getSize() > MAX_SIZE) {
            throw new ImageUploadException(HttpStatus.PAYLOAD_TOO_LARGE, "Ảnh không được lớn hơn 5 MB.");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException exception) {
            throw new ImageUploadException(HttpStatus.BAD_REQUEST, "Không đọc được file ảnh.");
        }
        // Do not trust a client-supplied extension or MIME type. Cloudinary performs
        // full image decoding; this header check rejects obvious non-image input early.
        if (!hasSupportedHeader(bytes)) {
            throw new ImageUploadException(HttpStatus.BAD_REQUEST, "Chỉ chấp nhận ảnh JPG, PNG hoặc WebP hợp lệ.");
        }
        if (!configured) {
            throw new ImageUploadException(HttpStatus.SERVICE_UNAVAILABLE, "Máy chủ chưa cấu hình dịch vụ upload ảnh.");
        }
        try {
            Map<?, ?> result = cloudinary.uploader().upload(bytes, Map.of(
                    "resource_type", "image",
                    "allowed_formats", List.of("jpg", "jpeg", "png", "webp"),
                    "public_id", "auction-items/" + UUID.randomUUID(),
                    "overwrite", false));
            Object url = result.get("secure_url");
            Object id = result.get("public_id");
            if (!(url instanceof String address) || !address.startsWith("https://")
                    || !(id instanceof String publicId) || publicId.isBlank()) {
                throw new ImageUploadException(HttpStatus.BAD_GATEWAY, "Dịch vụ upload trả về thông tin ảnh không hợp lệ.");
            }
            return new ImageUploadResponse(address, publicId);
        } catch (ImageUploadException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            // Provider errors can contain request/config details: never return them.
            throw new ImageUploadException(HttpStatus.BAD_GATEWAY, "Không tải được ảnh lên Cloudinary. Vui lòng thử lại.");
        }
    }

    private static boolean hasSupportedHeader(byte[] data) {
        boolean jpeg = data.length >= 3 && (data[0] & 255) == 255
                && (data[1] & 255) == 216 && (data[2] & 255) == 255;
        boolean png = data.length >= 8 && (data[0] & 255) == 137
                && data[1] == 80 && data[2] == 78 && data[3] == 71
                && data[4] == 13 && data[5] == 10 && data[6] == 26 && data[7] == 10;
        boolean webp = data.length >= 12 && data[0] == 'R' && data[1] == 'I'
                && data[2] == 'F' && data[3] == 'F' && data[8] == 'W'
                && data[9] == 'E' && data[10] == 'B' && data[11] == 'P';
        return jpeg || png || webp;
    }
}
