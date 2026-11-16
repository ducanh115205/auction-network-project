package com.javaweb.customExceptions;

import com.javaweb.controller.ImageUploadController;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// Scope changes to the new upload endpoint; leave existing API handlers intact.
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = ImageUploadController.class)
public class ImageUploadExceptionHandler {
    @ExceptionHandler(ImageUploadException.class)
    public ResponseEntity<String> upload(ImageUploadException exception) {
        return ResponseEntity.status(exception.getStatus()).body(exception.getMessage());
    }

}
