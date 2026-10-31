package com.javaweb.service;

import com.javaweb.model.request.UserLoginRequest;
import com.javaweb.model.request.UserRequest;
import jakarta.validation.Valid;

public interface UserService {
    String register(@Valid UserRequest request);

    String login(@Valid UserLoginRequest request);
}
