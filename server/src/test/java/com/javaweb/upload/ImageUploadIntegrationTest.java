package com.javaweb.upload;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import com.javaweb.entity.User;
import com.javaweb.enums.UserRole;
import com.javaweb.security.JwtProvider;
import com.javaweb.service.ImageUploadService;
import com.javaweb.customExceptions.ImageUploadException;
import java.io.IOException;
import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.*;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.util.LinkedMultiValueMap;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.config.import=",
        "tcp.server.port=0",
        "spring.datasource.url=jdbc:h2:mem:uploadtest;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "jwt.signerKey=upload-tests-only-secret-at-least-32-bytes",
        "jwt.issuer=upload-test", "jwt.expirationMinutes=5",
        "cloudinary.cloud-name=test-cloud", "cloudinary.api-key=test-key",
        "cloudinary.api-secret=test-secret"
})
class ImageUploadIntegrationTest {
    private static final String ENDPOINT = "/admin/uploads/images";
    private static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=");
    @Autowired TestRestTemplate http;
    @Autowired JwtProvider tokens;
    @MockitoBean Cloudinary cloudinary;
    Uploader uploader;

    @BeforeEach void setup() throws Exception {
        uploader = mock(Uploader.class);
        when(cloudinary.uploader()).thenReturn(uploader);
        when(uploader.upload(any(byte[].class), anyMap())).thenReturn(Map.of(
                "secure_url", "https://res.cloudinary.com/test/image.png",
                "public_id", "auction-items/test"));
    }

    private String token(UserRole role) {
        User user = new User();
        user.setId(123L); user.setUsername("upload-test"); user.setRole(role);
        return tokens.generateToken(user);
    }

    private ResponseEntity<String> upload(byte[] data, String field, String jwt) {
        var body = new LinkedMultiValueMap<String, Object>();
        if (data != null) body.add(field, new ByteArrayResource(data) {
            @Override public String getFilename() { return "test.png"; }
        });
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        if (jwt != null) headers.setBearerAuth(jwt);
        return http.postForEntity(ENDPOINT, new HttpEntity<>(body, headers), String.class);
    }

    @Test void adminUploadsRealMultipartAndReceivesUrl() throws Exception {
        var response = upload(PNG, "file", token(UserRole.admin));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).contains("\"url\"", "https://res.cloudinary.com/test/image.png", "\"publicId\"");
        verify(uploader).upload(eq(PNG), argThat(options ->
                "image".equals(options.get("resource_type"))
                && Boolean.FALSE.equals(options.get("overwrite"))
                && options.get("public_id").toString().startsWith("auction-items/")));
    }

    @Test void unauthenticatedAndUserCannotUpload() {
        assertThat(upload(PNG,"file",null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(upload(PNG,"file",token(UserRole.user)).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verifyNoInteractions(uploader);
    }

    @Test void missingWrongPartAndEmptyFileAreRejected() {
        String jwt = token(UserRole.admin);
        assertThat(upload(PNG,"wrong",jwt).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(upload(new byte[0],"file",jwt).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(uploader);
    }

    @Test void textDisguisedAsPngIsRejectedBeforeCloudinary() {
        assertThat(upload("not an image".getBytes(),"file",token(UserRole.admin)).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(uploader);
    }

    @Test void servletRejectsFileOverFiveMiB() {
        assertThat(upload(new byte[5 * 1024 * 1024 + 1],"file",token(UserRole.admin)).getStatusCode())
                .isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
        verifyNoInteractions(uploader);
    }

    @Test void upstreamErrorsDoNotLeakDetails() throws Exception {
        when(uploader.upload(any(byte[].class),anyMap())).thenThrow(new IOException("private-provider-detail"));
        var response = upload(PNG,"file",token(UserRole.admin));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(response.getBody()).doesNotContain("private-provider-detail");
    }

    @Test void invalidUpstreamResponseIsRejected() throws Exception {
        when(uploader.upload(any(byte[].class),anyMap())).thenReturn(Map.of("url","http://invalid"));
        assertThat(upload(PNG,"file",token(UserRole.admin)).getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
    }

    @Test void missingConfigurationDoesNotContactProvider() {
        var service = new ImageUploadService(cloudinary,"","","");
        assertThatThrownBy(() -> service.upload(new MockMultipartFile("file","a.png","image/png",PNG)))
                .isInstanceOfSatisfying(ImageUploadException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        verifyNoInteractions(uploader);
    }
}
