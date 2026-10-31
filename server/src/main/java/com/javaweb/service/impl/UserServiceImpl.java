package com.javaweb.service.impl;

import com.javaweb.entity.User;
import com.javaweb.enums.UserRole;
import com.javaweb.enums.UserStatus;
import com.javaweb.model.request.UserLoginRequest;
import com.javaweb.model.request.UserRequest;
import com.javaweb.repository.UserRepository;
import com.javaweb.security.JwtProvider;
import com.javaweb.service.UserService;
import lombok.RequiredArgsConstructor;
import org.modelmapper.ModelMapper;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

@Service
@Validated
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtProvider jwtProvider;
    private final ModelMapper modelMapper;

    @Override
    @Transactional
    public String register(UserRequest request) {
        String username = request.getUsername().trim();

        if (userRepository.existsByUsername(username)) {
            throw new IllegalArgumentException("Tên đăng nhập đã tồn tại");
        }

        String cccd = normalizeNullable(request.getCccd());
        if (cccd != null && userRepository.existsByCccd(cccd)) {
            throw new IllegalArgumentException("CCCD đã tồn tại");
        }

        User user = modelMapper.map(request, User.class);
        user.setUsername(username);
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setFullname(request.getFullname().trim());
        user.setCccd(cccd);
        user.setRole(UserRole.user);
        user.setStatus(UserStatus.active);

        userRepository.save(user);
        return "Đăng ký thành công";
    }

    @Override
    @Transactional(readOnly = true)
    public String login(UserLoginRequest request) {
        String username = request.getUsername().trim();
        var authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(username, request.getPassword()));

        User user = userRepository.findByUsername(authentication.getName())
                .orElseThrow(() -> new IllegalStateException("Không tìm thấy người dùng sau khi xác thực"));

        return jwtProvider.generateToken(user);
    }

    private static String normalizeNullable(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

}
