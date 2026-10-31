package com.javaweb.model.response;

import com.javaweb.enums.UserRole;
import com.javaweb.enums.UserStatus;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class UserResponse {
    private Long id;
    private String username;
    private String fullname;
    private String cccd;
    private UserRole role;
    private UserStatus status;
}
