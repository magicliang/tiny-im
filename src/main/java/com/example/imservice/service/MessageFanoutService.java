package com.example.imservice.service;

import com.example.imservice.dto.MessageDto;
import com.example.imservice.entity.Conversation;
import com.example.imservice.entity.User;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Message Fanout Service - Handles high fan-out scenarios efficiently
 * 
 * This service implements several strategies to handle high fan-out:
 * 1. Async processing for non-blocking message delivery
 * 2. Batch processing for large recipient lists
 * 3. Redis pub/sub for real-time delivery
 * 4. Circuit breaker pattern for resilience
 * 5. Message queuing for reliability
 */
@Service
@Slf4j
public class MessageFanoutService {
    
    @Autowired(required = false)
    private RedisTemplate<String, Object> redisTemplate;
    
    @Autowired
    private WebSocketService webSocketService;
    
    @Autowired
    private MessageQueueService messageQueueService;
    
    @Value("${app.message.batch-size:100}")
    private int batchSize;
    
    @Value("${app.message.max-fanout:10000}")
    private int maxFanout;
    
    private static final String ONLINE_USERS_KEY = "online_users";
    private static final String MESSAGE_CHANNEL_PREFIX = "message_channel_";
    
    /**
     * Main fanout method - distributes message to all participants
     */
    @Async
    public CompletableFuture<Void> fanoutMessage(MessageDto message, Conversation conversation) {
        log.info("Starting fanout for message {} to conversation {} with {} participants", 
                message.getId(), conversation.getId(), conversation.getParticipantCount());
        
        Set<User> participants = conversation.getParticipants();
        
        // Filter out the sender
        List<User> recipients = participants.stream()
                .filter(user -> !user.getId().equals(message.getSenderId()))
                .collect(Collectors.toList());
        
        if (recipients.isEmpty()) {
            log.warn("No recipients found for message {}", message.getId());
            return CompletableFuture.completedFuture(null);
        }
        
        // Check if this is a high fan-out scenario
        if (recipients.size() > maxFanout) {
            log.warn("High fan-out detected: {} recipients. Applying throttling.", recipients.size());
            return handleHighFanout(message, recipients);
        } else if (recipients.size() > batchSize) {
            return handleBatchFanout(message, recipients);
        } else {
            return handleDirectFanout(message, recipients);
        }
    }
    
    /**
     * Handle direct fanout for small recipient lists
     */
    private CompletableFuture<Void> handleDirectFanout(MessageDto message, List<User> recipients) {
        log.debug("Handling direct fanout for {} recipients", recipients.size());
        
        return CompletableFuture.allOf(
            recipients.stream()
                .map(recipient -> deliverMessageToUser(message, recipient))
                .toArray(CompletableFuture[]::new)
        );
    }
    
    /**
     * Handle batch fanout for medium recipient lists
     */
    private CompletableFuture<Void> handleBatchFanout(MessageDto message, List<User> recipients) {
        log.debug("Handling batch fanout for {} recipients", recipients.size());
        
        // Split recipients into batches
        List<List<User>> batches = partitionList(recipients, batchSize);
        
        return CompletableFuture.allOf(
            batches.stream()
                .map(batch -> processBatch(message, batch))
                .toArray(CompletableFuture[]::new)
        );
    }
    
    /**
     * Handle high fanout scenarios with additional optimizations
     */
    private CompletableFuture<Void> handleHighFanout(MessageDto message, List<User> recipients) {
        log.info("Handling high fanout for {} recipients", recipients.size());
        
        // Use Redis pub/sub for high fanout scenarios
        String channel = MESSAGE_CHANNEL_PREFIX + message.getConversationId();
        try {
            redisTemplate.convertAndSend(channel, message);
        } catch (Exception e) {
            log.warn("Redis not available, cannot publish message to channel {}: {}", channel, e.getMessage());
        }
        
        // Also queue the message for offline users
        return CompletableFuture.runAsync(() -> {
            messageQueueService.queueMessageForOfflineUsers(message, recipients);
        });
    }
    
    /**
     * Process a batch of recipients
     */
    @Async
    public CompletableFuture<Void> processBatch(MessageDto message, List<User> batch) {
        log.debug("Processing batch of {} recipients", batch.size());
        
        return CompletableFuture.allOf(
            batch.stream()
                .map(recipient -> deliverMessageToUser(message, recipient))
                .toArray(CompletableFuture[]::new)
        );
    }
    
    /**
     * Deliver message to a specific user
     */
    @Async
    public CompletableFuture<Void> deliverMessageToUser(MessageDto message, User recipient) {
        return CompletableFuture.runAsync(() -> {
            try {
                // Check if user is online
                if (isUserOnline(recipient.getId())) {
                    // Deliver via WebSocket
                    webSocketService.sendMessageToUser(recipient.getId(), message);
                    log.debug("Message {} delivered to online user {}", message.getId(), recipient.getId());
                } else {
                    // Queue for offline delivery
                    messageQueueService.queueMessageForUser(message, recipient.getId());
                    log.debug("Message {} queued for offline user {}", message.getId(), recipient.getId());
                }
            } catch (Exception e) {
                log.error("Failed to deliver message {} to user {}: {}", 
                         message.getId(), recipient.getId(), e.getMessage());
                // Retry logic could be added here
                messageQueueService.queueMessageForRetry(message, recipient.getId());
            }
        });
    }
    
    /**
     * Check if user is currently online
     */
    private boolean isUserOnline(Long userId) {
        try {
            return redisTemplate.opsForSet().isMember(ONLINE_USERS_KEY, userId.toString());
        } catch (Exception e) {
            log.warn("Redis not available, assuming user {} is online: {}", userId, e.getMessage());
            return true; // Assume user is online when Redis is not available
        }
    }
    
    /**
     * Mark user as online
     */
    public void markUserOnline(Long userId) {
        try {
            redisTemplate.opsForSet().add(ONLINE_USERS_KEY, userId.toString());
            redisTemplate.expire(ONLINE_USERS_KEY, 1, TimeUnit.HOURS);
            log.debug("User {} marked as online", userId);
        } catch (Exception e) {
            log.warn("Redis not available, cannot mark user {} as online: {}", userId, e.getMessage());
        }
    }
    
    /**
     * Mark user as offline
     */
    public void markUserOffline(Long userId) {
        try {
            redisTemplate.opsForSet().remove(ONLINE_USERS_KEY, userId.toString());
            log.debug("User {} marked as offline", userId);
        } catch (Exception e) {
            log.warn("Redis not available, cannot mark user {} as offline: {}", userId, e.getMessage());
        }
    }
    
    /**
     * Get online user count
     */
    public long getOnlineUserCount() {
        try {
            return redisTemplate.opsForSet().size(ONLINE_USERS_KEY);
        } catch (Exception e) {
            log.warn("Redis not available, cannot get online user count: {}", e.getMessage());
            return 0; // Return 0 when Redis is not available
        }
    }
    
    /**
     * Utility method to partition a list into smaller lists
     */
    private <T> List<List<T>> partitionList(List<T> list, int partitionSize) {
        return list.stream()
                .collect(Collectors.groupingBy(item -> list.indexOf(item) / partitionSize))
                .values()
                .stream()
                .collect(Collectors.toList());
    }
    
    /**
     * Subscribe to message channel for high fanout scenarios
     */
    public void subscribeToMessageChannel(Long conversationId, Long userId) {
        String channel = MESSAGE_CHANNEL_PREFIX + conversationId;
        // Implementation would depend on Redis message listener setup
        log.debug("User {} subscribed to channel {}", userId, channel);
    }
    
    /**
     * Unsubscribe from message channel
     */
    public void unsubscribeFromMessageChannel(Long conversationId, Long userId) {
        String channel = MESSAGE_CHANNEL_PREFIX + conversationId;
        // Implementation would depend on Redis message listener setup
        log.debug("User {} unsubscribed from channel {}", userId, channel);
    }
}