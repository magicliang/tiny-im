package com.example.imservice.dto;

import com.example.imservice.entity.User;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import javax.validation.constraints.Email;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserDto {
    
    private Long id;
    
    @NotBlank
    @Size(min = 3, max = 50)
    private String username;
    
    @NotBlank
    @Email
    private String email;
    
    private String displayName;
    
    private String avatarUrl;
    
    private User.UserStatus status;
    
    private LocalDateTime lastSeen;
    
    private LocalDateTime createdAt;
    
    // Constructor for public user info (without sensitive data)
    public UserDto(Long id, String username, String displayName, String avatarUrl, User.UserStatus status) {
        this.id = id;
        this.username = username;
        this.displayName = displayName;
        this.avatarUrl = avatarUrl;
        this.status = status;
    }
    
    // Registration DTO
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RegisterRequest {
        @NotBlank
        @Size(min = 3, max = 50)
        private String username;
        
        @NotBlank
        @Email
        private String email;
        
        @NotBlank
        @Size(min = 6, max = 100)
        private String password;
        
        private String displayName;
    }
    
    // Login DTO
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LoginRequest {
        @NotBlank
        private String username;
        
        @NotBlank
        private String password;
    }
    
    // Update Profile DTO
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateProfileRequest {
        private String displayName;
        private String avatarUrl;
        private User.UserStatus status;
    }
}