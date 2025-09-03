package com.example.imservice.performance;

import com.example.imservice.dto.MessageDto;
import com.example.imservice.entity.Conversation;
import com.example.imservice.entity.User;
import com.example.imservice.service.MessageFanoutService;
import com.example.imservice.service.WebSocketService;
import com.example.imservice.service.MessageQueueService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Performance tests for high fan-out scenarios
 * These tests validate the system's ability to handle large groups efficiently
 */
@ExtendWith(MockitoExtension.class)
class HighFanoutPerformanceTest {
    
    @Mock
    private RedisTemplate<String, Object> redisTemplate;
    
    @Mock
    private WebSocketService webSocketService;
    
    @Mock
    private MessageQueueService messageQueueService;
    
    @Mock
    private SetOperations<String, Object> setOperations;
    
    private MessageFanoutService messageFanoutService;
    
    @BeforeEach
    void setUp() {
        messageFanoutService = new MessageFanoutService();
        ReflectionTestUtils.setField(messageFanoutService, "redisTemplate", redisTemplate);
        ReflectionTestUtils.setField(messageFanoutService, "webSocketService", webSocketService);
        ReflectionTestUtils.setField(messageFanoutService, "messageQueueService", messageQueueService);
        
        // Configure batch sizes for testing
        ReflectionTestUtils.setField(messageFanoutService, "batchSize", 100);
        ReflectionTestUtils.setField(messageFanoutService, "maxFanout", 1000);
        
        when(redisTemplate.opsForSet()).thenReturn(setOperations);
    }
    
    @Test
    void testSmallGroupFanout_Under100Users() throws Exception {
        // Given: Small group with 50 users
        Conversation conversation = createConversation(50);
        MessageDto message = createTestMessage(conversation.getId());
        
        // Mock all users as online
        when(setOperations.isMember(anyString(), anyString())).thenReturn(true);
        
        // When
        long startTime = System.currentTimeMillis();
        CompletableFuture<Void> result = messageFanoutService.fanoutMessage(message, conversation);
        result.get(5, TimeUnit.SECONDS);
        long endTime = System.currentTimeMillis();
        
        // Then
        long duration = endTime - startTime;
        assertTrue(duration < 1000, "Small group fanout should complete within 1 second, took: " + duration + "ms");
        
        // Verify direct fanout was used (WebSocket calls for each recipient except sender)
        verify(webSocketService, times(49)).sendMessageToUser(anyLong(), eq(message));
        verify(redisTemplate, never()).convertAndSend(anyString(), any());
    }
    
    @Test
    void testMediumGroupFanout_100To1000Users() throws Exception {
        // Given: Medium group with 500 users
        Conversation conversation = createConversation(500);
        MessageDto message = createTestMessage(conversation.getId());
        
        // Mock all users as online
        when(setOperations.isMember(anyString(), anyString())).thenReturn(true);
        
        // When
        long startTime = System.currentTimeMillis();
        CompletableFuture<Void> result = messageFanoutService.fanoutMessage(message, conversation);
        result.get(10, TimeUnit.SECONDS);
        long endTime = System.currentTimeMillis();
        
        // Then
        long duration = endTime - startTime;
        assertTrue(duration < 5000, "Medium group fanout should complete within 5 seconds, took: " + duration + "ms");
        
        // Verify batch fanout was used
        verify(webSocketService, times(499)).sendMessageToUser(anyLong(), eq(message));
        verify(redisTemplate, never()).convertAndSend(anyString(), any());
    }
    
    @Test
    void testLargeGroupFanout_Over1000Users() throws Exception {
        // Given: Large group with 2000 users
        Conversation conversation = createConversation(2000);
        MessageDto message = createTestMessage(conversation.getId());
        
        // When
        long startTime = System.currentTimeMillis();
        CompletableFuture<Void> result = messageFanoutService.fanoutMessage(message, conversation);
        result.get(15, TimeUnit.SECONDS);
        long endTime = System.currentTimeMillis();
        
        // Then
        long duration = endTime - startTime;
        assertTrue(duration < 2000, "Large group fanout should complete within 2 seconds, took: " + duration + "ms");
        
        // Verify pub/sub fanout was used
        verify(redisTemplate).convertAndSend(eq("message_channel_" + conversation.getId()), eq(message));
        verify(messageQueueService).queueMessageForOfflineUsers(eq(message), anyList());
        
        // WebSocket service should not be called directly for large groups
        verify(webSocketService, never()).sendMessageToUser(anyLong(), eq(message));
    }
    
    @Test
    void testVeryLargeGroupFanout_10000Users() throws Exception {
        // Given: Very large group with 10,000 users
        Conversation conversation = createConversation(10000);
        MessageDto message = createTestMessage(conversation.getId());
        
        // When
        long startTime = System.currentTimeMillis();
        CompletableFuture<Void> result = messageFanoutService.fanoutMessage(message, conversation);
        result.get(20, TimeUnit.SECONDS);
        long endTime = System.currentTimeMillis();
        
        // Then
        long duration = endTime - startTime;
        assertTrue(duration < 3000, "Very large group fanout should complete within 3 seconds, took: " + duration + "ms");
        
        // Verify pub/sub fanout was used
        verify(redisTemplate).convertAndSend(eq("message_channel_" + conversation.getId()), eq(message));
        verify(messageQueueService).queueMessageForOfflineUsers(eq(message), anyList());
    }
    
    @Test
    void testMixedOnlineOfflineUsers() throws Exception {
        // Given: Group with 1000 users, 70% online, 30% offline
        Conversation conversation = createConversation(1000);
        MessageDto message = createTestMessage(conversation.getId());
        
        // Mock 70% of users as online
        when(setOperations.isMember(anyString(), anyString())).thenAnswer(invocation -> {
            // Simulate 70% online rate
            return Math.random() < 0.7;
        });
        
        // When
        long startTime = System.currentTimeMillis();
        CompletableFuture<Void> result = messageFanoutService.fanoutMessage(message, conversation);
        result.get(15, TimeUnit.SECONDS);
        long endTime = System.currentTimeMillis();
        
        // Then
        long duration = endTime - startTime;
        assertTrue(duration < 3000, "Mixed online/offline fanout should complete within 3 seconds, took: " + duration + "ms");
        
        // Verify pub/sub was used for large group
        verify(redisTemplate).convertAndSend(eq("message_channel_" + conversation.getId()), eq(message));
        verify(messageQueueService).queueMessageForOfflineUsers(eq(message), anyList());
    }
    
    @Test
    void testConcurrentFanouts() throws Exception {
        // Given: Multiple concurrent fanouts to different groups
        Conversation[] conversations = {
            createConversation(100),
            createConversation(500),
            createConversation(1000)
        };
        
        MessageDto[] messages = {
            createTestMessage(conversations[0].getId()),
            createTestMessage(conversations[1].getId()),
            createTestMessage(conversations[2].getId())
        };
        
        when(setOperations.isMember(anyString(), anyString())).thenReturn(true);
        
        // When: Execute concurrent fanouts
        long startTime = System.currentTimeMillis();
        CompletableFuture<Void>[] futures = new CompletableFuture[3];
        
        for (int i = 0; i < 3; i++) {
            futures[i] = messageFanoutService.fanoutMessage(messages[i], conversations[i]);
        }
        
        CompletableFuture.allOf(futures).get(20, TimeUnit.SECONDS);
        long endTime = System.currentTimeMillis();
        
        // Then
        long duration = endTime - startTime;
        assertTrue(duration < 10000, "Concurrent fanouts should complete within 10 seconds, took: " + duration + "ms");
        
        // Verify appropriate strategies were used
        verify(webSocketService, atLeast(99)).sendMessageToUser(anyLong(), any(MessageDto.class)); // Small + medium groups
        verify(redisTemplate, atLeast(1)).convertAndSend(anyString(), any(MessageDto.class)); // Large group
    }
    
    @Test
    void testFanoutWithFailures() throws Exception {
        // Given: Group with 200 users, some WebSocket deliveries will fail
        Conversation conversation = createConversation(200);
        MessageDto message = createTestMessage(conversation.getId());
        
        when(setOperations.isMember(anyString(), anyString())).thenReturn(true);
        
        // Mock some WebSocket deliveries to fail
        doThrow(new RuntimeException("WebSocket error"))
            .when(webSocketService).sendMessageToUser(anyLong(), eq(message));
        
        // When
        long startTime = System.currentTimeMillis();
        CompletableFuture<Void> result = messageFanoutService.fanoutMessage(message, conversation);
        result.get(10, TimeUnit.SECONDS);
        long endTime = System.currentTimeMillis();
        
        // Then: Should complete despite failures
        long duration = endTime - startTime;
        assertTrue(duration < 5000, "Fanout with failures should complete within 5 seconds, took: " + duration + "ms");
        
        // Verify retry mechanism was triggered
        verify(messageQueueService, atLeast(1)).queueMessageForRetry(eq(message), anyLong());
    }
    
    @Test
    void testMemoryUsageDuringLargeFanout() throws Exception {
        // Given: Very large group to test memory efficiency
        Conversation conversation = createConversation(5000);
        MessageDto message = createTestMessage(conversation.getId());
        
        // When
        Runtime runtime = Runtime.getRuntime();
        long memoryBefore = runtime.totalMemory() - runtime.freeMemory();
        
        CompletableFuture<Void> result = messageFanoutService.fanoutMessage(message, conversation);
        result.get(15, TimeUnit.SECONDS);
        
        // Force garbage collection
        System.gc();
        Thread.sleep(1000);
        
        long memoryAfter = runtime.totalMemory() - runtime.freeMemory();
        
        // Then: Memory usage should not increase significantly
        long memoryIncrease = memoryAfter - memoryBefore;
        long maxAllowedIncrease = 50 * 1024 * 1024; // 50MB
        
        assertTrue(memoryIncrease < maxAllowedIncrease, 
            "Memory increase should be less than 50MB, actual: " + (memoryIncrease / 1024 / 1024) + "MB");
    }
    
    // Helper methods
    
    private Conversation createConversation(int participantCount) {
        Conversation conversation = new Conversation();
        conversation.setId(1L);
        conversation.setName("Test Group " + participantCount);
        conversation.setType(Conversation.ConversationType.GROUP);
        
        Set<User> participants = new HashSet<>();
        
        // Add sender
        User sender = new User();
        sender.setId(1L);
        sender.setUsername("sender");
        participants.add(sender);
        
        // Add recipients
        for (int i = 2; i <= participantCount; i++) {
            User user = new User();
            user.setId((long) i);
            user.setUsername("user" + i);
            participants.add(user);
        }
        
        conversation.setParticipants(participants);
        return conversation;
    }
    
    private MessageDto createTestMessage(Long conversationId) {
        MessageDto message = new MessageDto();
        message.setId(1L);
        message.setContent("Performance test message");
        message.setSenderId(1L);
        message.setConversationId(conversationId);
        return message;
    }
}