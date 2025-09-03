package com.example.imservice.service;

import com.example.imservice.dto.MessageDto;
import com.example.imservice.entity.Conversation;
import com.example.imservice.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MessageFanoutServiceTest {
    
    @Mock
    private RedisTemplate<String, Object> redisTemplate;
    
    @Mock
    private WebSocketService webSocketService;
    
    @Mock
    private MessageQueueService messageQueueService;
    
    @Mock
    private SetOperations<String, Object> setOperations;
    
    @InjectMocks
    private MessageFanoutService messageFanoutService;
    
    private MessageDto testMessage;
    private Conversation testConversation;
    private User sender;
    private User recipient1;
    private User recipient2;
    
    @BeforeEach
    void setUp() {
        // Set up test data
        sender = new User();
        sender.setId(1L);
        sender.setUsername("sender");
        
        recipient1 = new User();
        recipient1.setId(2L);
        recipient1.setUsername("recipient1");
        
        recipient2 = new User();
        recipient2.setId(3L);
        recipient2.setUsername("recipient2");
        
        testMessage = new MessageDto();
        testMessage.setId(1L);
        testMessage.setContent("Test message");
        testMessage.setSenderId(1L);
        testMessage.setConversationId(1L);
        
        testConversation = new Conversation();
        testConversation.setId(1L);
        testConversation.setName("Test Conversation");
        testConversation.setType(Conversation.ConversationType.GROUP);
        
        Set<User> participants = new HashSet<>();
        participants.add(sender);
        participants.add(recipient1);
        participants.add(recipient2);
        testConversation.setParticipants(participants);
        
        // Set up Redis mock
        when(redisTemplate.opsForSet()).thenReturn(setOperations);
        
        // Set batch size for testing
        ReflectionTestUtils.setField(messageFanoutService, "batchSize", 2);
        ReflectionTestUtils.setField(messageFanoutService, "maxFanout", 5);
    }
    
    @Test
    void testFanoutMessage_SmallGroup_DirectFanout() throws Exception {
        // Given
        when(setOperations.isMember(anyString(), anyString())).thenReturn(true);
        
        // When
        CompletableFuture<Void> result = messageFanoutService.fanoutMessage(testMessage, testConversation);
        
        // Then
        assertNotNull(result);
        result.get(); // Wait for completion
        
        // Verify WebSocket service was called for each recipient (excluding sender)
        verify(webSocketService, times(2)).sendMessageToUser(anyLong(), eq(testMessage));
        verify(webSocketService).sendMessageToUser(2L, testMessage);
        verify(webSocketService).sendMessageToUser(3L, testMessage);
    }
    
    @Test
    void testFanoutMessage_LargeGroup_BatchFanout() throws Exception {
        // Given - Create a larger group
        Set<User> largeGroup = new HashSet<>();
        largeGroup.add(sender);
        for (int i = 2; i <= 4; i++) {
            User user = new User();
            user.setId((long) i);
            user.setUsername("user" + i);
            largeGroup.add(user);
        }
        testConversation.setParticipants(largeGroup);
        
        when(setOperations.isMember(anyString(), anyString())).thenReturn(true);
        
        // When
        CompletableFuture<Void> result = messageFanoutService.fanoutMessage(testMessage, testConversation);
        
        // Then
        assertNotNull(result);
        result.get(); // Wait for completion
        
        // Verify WebSocket service was called for each recipient
        verify(webSocketService, times(3)).sendMessageToUser(anyLong(), eq(testMessage));
    }
    
    @Test
    void testFanoutMessage_HighFanout_UsesRedisPublish() throws Exception {
        // Given - Create a very large group
        Set<User> veryLargeGroup = new HashSet<>();
        veryLargeGroup.add(sender);
        for (int i = 2; i <= 10; i++) {
            User user = new User();
            user.setId((long) i);
            user.setUsername("user" + i);
            veryLargeGroup.add(user);
        }
        testConversation.setParticipants(veryLargeGroup);
        
        // When
        CompletableFuture<Void> result = messageFanoutService.fanoutMessage(testMessage, testConversation);
        
        // Then
        assertNotNull(result);
        result.get(); // Wait for completion
        
        // Verify Redis pub/sub was used
        verify(redisTemplate).convertAndSend(eq("message_channel_1"), eq(testMessage));
        verify(messageQueueService).queueMessageForOfflineUsers(eq(testMessage), anyList());
    }
    
    @Test
    void testDeliverMessageToUser_OnlineUser_SendsViaWebSocket() throws Exception {
        // Given
        when(setOperations.isMember("online_users", "2")).thenReturn(true);
        
        // When
        CompletableFuture<Void> result = messageFanoutService.deliverMessageToUser(testMessage, recipient1);
        
        // Then
        assertNotNull(result);
        result.get(); // Wait for completion
        
        verify(webSocketService).sendMessageToUser(2L, testMessage);
        verify(messageQueueService, never()).queueMessageForUser(any(), any());
    }
    
    @Test
    void testDeliverMessageToUser_OfflineUser_QueuesMessage() throws Exception {
        // Given
        when(setOperations.isMember("online_users", "2")).thenReturn(false);
        
        // When
        CompletableFuture<Void> result = messageFanoutService.deliverMessageToUser(testMessage, recipient1);
        
        // Then
        assertNotNull(result);
        result.get(); // Wait for completion
        
        verify(messageQueueService).queueMessageForUser(testMessage, 2L);
        verify(webSocketService, never()).sendMessageToUser(anyLong(), any());
    }
    
    @Test
    void testDeliverMessageToUser_WebSocketException_QueuesForRetry() throws Exception {
        // Given
        when(setOperations.isMember("online_users", "2")).thenReturn(true);
        doThrow(new RuntimeException("WebSocket error")).when(webSocketService)
                .sendMessageToUser(2L, testMessage);
        
        // When
        CompletableFuture<Void> result = messageFanoutService.deliverMessageToUser(testMessage, recipient1);
        
        // Then
        assertNotNull(result);
        result.get(); // Wait for completion
        
        verify(messageQueueService).queueMessageForRetry(testMessage, 2L);
    }
    
    @Test
    void testMarkUserOnline() {
        // When
        messageFanoutService.markUserOnline(1L);
        
        // Then
        verify(setOperations).add("online_users", "1");
        verify(redisTemplate).expire(eq("online_users"), eq(1L), any());
    }
    
    @Test
    void testMarkUserOffline() {
        // When
        messageFanoutService.markUserOffline(1L);
        
        // Then
        verify(setOperations).remove("online_users", "1");
    }
    
    @Test
    void testGetOnlineUserCount() {
        // Given
        when(setOperations.size("online_users")).thenReturn(5L);
        
        // When
        long count = messageFanoutService.getOnlineUserCount();
        
        // Then
        assertEquals(5L, count);
        verify(setOperations).size("online_users");
    }
    
    @Test
    void testFanoutMessage_EmptyRecipients_CompletesImmediately() throws Exception {
        // Given - Conversation with only sender
        Set<User> singleUserGroup = new HashSet<>();
        singleUserGroup.add(sender);
        testConversation.setParticipants(singleUserGroup);
        
        // When
        CompletableFuture<Void> result = messageFanoutService.fanoutMessage(testMessage, testConversation);
        
        // Then
        assertNotNull(result);
        result.get(); // Should complete immediately
        
        // Verify no delivery attempts were made
        verify(webSocketService, never()).sendMessageToUser(anyLong(), any());
        verify(messageQueueService, never()).queueMessageForUser(any(), any());
    }
    
    @Test
    void testSubscribeToMessageChannel() {
        // When
        messageFanoutService.subscribeToMessageChannel(1L, 2L);
        
        // Then - This is mainly for logging, so we just verify it doesn't throw
        // In a real implementation, this would set up Redis message listeners
        assertDoesNotThrow(() -> messageFanoutService.subscribeToMessageChannel(1L, 2L));
    }
    
    @Test
    void testUnsubscribeFromMessageChannel() {
        // When
        messageFanoutService.unsubscribeFromMessageChannel(1L, 2L);
        
        // Then - This is mainly for logging, so we just verify it doesn't throw
        assertDoesNotThrow(() -> messageFanoutService.unsubscribeFromMessageChannel(1L, 2L));
    }
}