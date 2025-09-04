package com.example.imservice;

import com.example.imservice.entity.User;
import com.example.imservice.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;

@SpringBootTest
@ActiveProfiles("test")
public class SimpleApplicationTest {

    @Autowired
    private UserRepository userRepository;

    @Test
    public void contextLoads() {
        // 测试Spring上下文是否能正常加载
        assert userRepository != null;
    }

    @Test
    public void testBasicDatabaseOperations() {
        // 测试基本的数据库操作
        User testUser = new User();
        testUser.setUsername("testuser123");
        testUser.setEmail("test123@example.com");
        testUser.setPassword("password123");
        testUser.setDisplayName("Test User");
        testUser.setStatus(User.UserStatus.ONLINE);
        testUser.setCreatedAt(LocalDateTime.now());
        testUser.setUpdatedAt(LocalDateTime.now());

        // 保存用户
        User savedUser = userRepository.save(testUser);
        assert savedUser.getId() != null;
        System.out.println("✅ 用户保存成功，ID: " + savedUser.getId());

        // 查询用户
        User foundUser = userRepository.findByUsername("testuser123").orElse(null);
        assert foundUser != null;
        assert foundUser.getEmail().equals("test123@example.com");
        System.out.println("✅ 用户查询成功: " + foundUser.getUsername());

        // 清理数据
        userRepository.delete(savedUser);
        System.out.println("✅ 测试数据清理完成");
    }
}