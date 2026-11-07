package com.javaweb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.javaweb.entity.User;
import com.javaweb.config.ModelMapperConfig;
import com.javaweb.enums.UserRole;
import com.javaweb.enums.UserStatus;
import com.javaweb.model.request.UserLoginRequest;
import com.javaweb.model.request.UserRequest;
import com.javaweb.repository.UserRepository;
import com.javaweb.security.JwtProvider;
import com.javaweb.service.impl.UserServiceImpl;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.modelmapper.ModelMapper;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class UserServiceImplTest {
    private final UserRepository userRepository = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final AuthenticationManager authenticationManager = mock(AuthenticationManager.class);
    private final JwtProvider jwtProvider = mock(JwtProvider.class);
    private final ModelMapper modelMapper = new ModelMapperConfig().modelMapper();
    private final UserServiceImpl userService = new UserServiceImpl(
            userRepository,
            passwordEncoder,
            authenticationManager,
            jwtProvider,
            modelMapper);

    @Test
    void registerEncodesPasswordAndCreatesActiveUser() {
        UserRequest request = new UserRequest(
                "alice", "secret123", "Alice Nguyen", "012345678901");
        when(userRepository.existsByUsername("alice")).thenReturn(false);
        when(userRepository.existsByCccd("012345678901")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        String result = userService.register(request);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User savedUser = captor.getValue();
        assertThat(result).isEqualTo("Đăng ký thành công");
        assertThat(savedUser.getUsername()).isEqualTo("alice");
        assertThat(savedUser.getFullname()).isEqualTo("Alice Nguyen");
        assertThat(savedUser.getCccd()).isEqualTo("012345678901");
        assertThat(passwordEncoder.matches("secret123", savedUser.getPassword())).isTrue();
        assertThat(savedUser.getRole()).isEqualTo(UserRole.user);
        assertThat(savedUser.getStatus()).isEqualTo(UserStatus.active);
    }

    @Test
    void loginAuthenticatesAndReturnsJwt() {
        UserLoginRequest request = new UserLoginRequest("alice", "secret123");
        Authentication authentication = mock(Authentication.class);
        User user = new User();
        user.setId(1L);
        user.setUsername("alice");
        user.setRole(UserRole.user);
        user.setStatus(UserStatus.active);

        when(authenticationManager.authenticate(any())).thenReturn(authentication);
        when(authentication.getName()).thenReturn("alice");
        when(userRepository.findByUsername("alice")).thenReturn(Optional.of(user));
        when(jwtProvider.generateToken(user)).thenReturn("signed.jwt.token");

        String token = userService.login(request);

        assertThat(token).isEqualTo("signed.jwt.token");
        verify(authenticationManager).authenticate(any());
        verify(jwtProvider).generateToken(user);
    }

}
