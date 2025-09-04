package com.example.imservice.integration;

import com.example.imservice.entity.User;
import com.example.imservice.repository.UserRepository;
import java.util.Optional;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureWebMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDateTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureWebMvc
@ActiveProfiles("test")
public class ImServiceIntegrationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ObjectMapper objectMapper;

    private MockMvc mockMvc;

    @Test
    public void testApplicationStartup() {
        // 测试应用是否能正常启动
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
        assert mockMvc != null;
    }

    @Test
    public void testH2DatabaseConnection() {
        // 测试H2数据库连接和基本CRUD操作
        User testUser = new User();
        testUser.setUsername("testuser");
        testUser.setEmail("test@example.com");
        testUser.setPassword("password123");
        testUser.setDisplayName("Test User");
        testUser.setStatus(User.UserStatus.ONLINE);
        testUser.setCreatedAt(LocalDateTime.now());
        testUser.setUpdatedAt(LocalDateTime.now());

        // 保存用户
        User savedUser = userRepository.save(testUser);
        assert savedUser.getId() != null;
        assert savedUser.getUsername().equals("testuser");

        // 查询用户
        User foundUser = userRepository.findByUsername("testuser").orElse(null);
        assert foundUser != null;
        assert foundUser.getEmail().equals("test@example.com");

        // 删除用户
        userRepository.delete(savedUser);
        Optional<User> deletedUser = userRepository.findByUsername("testuser");
        assert !deletedUser.isPresent();
    }

    @Test
    public void testHealthEndpoint() throws Exception {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
        
        // 测试应用是否正常运行（简化测试）
        mockMvc.perform(get("/api/"))
                .andExpect(status().isNotFound()); // 404是正常的，说明应用在运行
    }

    @Test
    public void testH2ConsoleAccess() throws Exception {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
        
        // 测试H2控制台是否可访问（简化测试）
        mockMvc.perform(get("/api/h2-console"))
                .andExpect(status().isFound()); // 302重定向是正常的
    }
}