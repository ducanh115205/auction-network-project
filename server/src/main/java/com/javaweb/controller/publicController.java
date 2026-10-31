package com.javaweb.controller;

import com.javaweb.model.request.UserLoginRequest;
import com.javaweb.model.request.UserRequest;
import com.javaweb.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class publicController {
    private final UserService userService;

    @PostMapping("/public/login")
    public ResponseEntity<String> login(@RequestBody @Valid UserLoginRequest request) {
        return ResponseEntity.ok(userService.login(request));
    }

    @PostMapping("/public/register")
    public ResponseEntity<String> register(@RequestBody @Valid UserRequest request) {
        return ResponseEntity.ok(userService.register(request));
    }
}
