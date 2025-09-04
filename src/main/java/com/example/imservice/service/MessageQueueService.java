package com.example.imservice.service;

import com.example.imservice.dto.MessageDto;
import com.example.imservice.entity.User;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Message Queue Service - Handles offline message delivery and retry logic
 */
@Service
@Slf4j
public class MessageQueueService {
    
    @Autowired(required = false)
    private RedisTemplate<String, Object> redisTemplate;
    
    @Autowired
    private ObjectMapper objectMapper;
    
    private static final String OFFLINE_QUEUE_PREFIX = "offline_queue_";
    private static final String RETRY_QUEUE_PREFIX = "retry_queue_";
    private static final String FAILED_QUEUE_PREFIX = "failed_queue_";
    private static final int MAX_RETRY_ATTEMPTS = 3;
    private static final int RETRY_DELAY_MINUTES = 5;
    
    /**
     * Queue message for a specific user (offline delivery)
     */
    public void queueMessageForUser(MessageDto message, Long userId) {
        if (redisTemplate == null) {
            log.warn("Redis not available, cannot queue message {} for user {}", message.getId(), userId);
            return;
        }
        
        try {
            String queueKey = OFFLINE_QUEUE_PREFIX + userId;
            String messageJson = objectMapper.writeValueAsString(message);
            
            redisTemplate.opsForList().leftPush(queueKey, messageJson);
            redisTemplate.expire(queueKey, 7, TimeUnit.DAYS); // Keep for 7 days
            
            log.debug("Message {} queued for user {}", message.getId(), userId);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize message for queuing: {}", e.getMessage());
        }
    }
    
    /**
     * Queue message for multiple offline users
     */
    public void queueMessageForOfflineUsers(MessageDto message, List<User> users) {
        users.parallelStream().forEach(user -> {
            if (!isUserOnline(user.getId())) {
                queueMessageForUser(message, user.getId());
            }
        });
    }
    
    /**
     * Queue message for retry
     */
    public void queueMessageForRetry(MessageDto message, Long userId) {
        if (redisTemplate == null) {
            log.warn("Redis not available, cannot queue message {} for retry for user {}", message.getId(), userId);
            return;
        }
        
        try {
            String retryKey = RETRY_QUEUE_PREFIX + userId;
            RetryMessage retryMessage = new RetryMessage(message, userId, 1, System.currentTimeMillis());
            String messageJson = objectMapper.writeValueAsString(retryMessage);
            
            redisTemplate.opsForList().leftPush(retryKey, messageJson);
            redisTemplate.expire(retryKey, 1, TimeUnit.HOURS);
            
            log.debug("Message {} queued for retry for user {}", message.getId(), userId);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize retry message: {}", e.getMessage());
        }
    }
    
    /**
     * Get queued messages for a user when they come online
     */
    public List<MessageDto> getQueuedMessages(Long userId) {
        if (redisTemplate == null) {
            log.warn("Redis not available, cannot get queued messages for user {}", userId);
            return java.util.Collections.emptyList();
        }
        
        String queueKey = OFFLINE_QUEUE_PREFIX + userId;
        List<Object> queuedMessages = redisTemplate.opsForList().range(queueKey, 0, -1);
        
        if (queuedMessages != null && !queuedMessages.isEmpty()) {
            // Clear the queue
            redisTemplate.delete(queueKey);
            
            return queuedMessages.stream()
                    .map(this::deserializeMessage)
                    .filter(msg -> msg != null)
                    .collect(java.util.stream.Collectors.toList());
        }
        
        return java.util.Collections.emptyList();
    }
    
    /**
     * Process retry queue - scheduled task
     */
    @Scheduled(fixedDelay = 300000) // Run every 5 minutes
    public void processRetryQueue() {
        log.debug("Processing retry queue...");
        
        if (redisTemplate == null) {
            log.debug("Redis not available, skipping retry queue processing");
            return;
        }
        
        try {
            Set<String> retryKeys = redisTemplate.keys(RETRY_QUEUE_PREFIX + "*");
            if (retryKeys == null || retryKeys.isEmpty()) {
                return;
            }
            
            for (String retryKey : retryKeys) {
                processRetryQueueForKey(retryKey);
            }
        } catch (Exception e) {
            log.warn("Redis not available, skipping retry queue processing: {}", e.getMessage());
        }
    }
    
    /**
     * Process retry queue for a specific key
     */
    private void processRetryQueueForKey(String retryKey) {
        List<Object> retryMessages = redisTemplate.opsForList().range(retryKey, 0, -1);
        if (retryMessages == null || retryMessages.isEmpty()) {
            return;
        }
        
        for (Object obj : retryMessages) {
            try {
                RetryMessage retryMessage = objectMapper.readValue(obj.toString(), RetryMessage.class);
                
                // Check if enough time has passed for retry
                long timeSinceLastAttempt = System.currentTimeMillis() - retryMessage.getLastAttemptTime();
                if (timeSinceLastAttempt < RETRY_DELAY_MINUTES * 60 * 1000) {
                    continue; // Not ready for retry yet
                }
                
                // Remove from retry queue
                redisTemplate.opsForList().remove(retryKey, 1, obj);
                
                if (retryMessage.getAttemptCount() >= MAX_RETRY_ATTEMPTS) {
                    // Move to failed queue
                    moveToFailedQueue(retryMessage);
                    log.warn("Message {} failed after {} attempts for user {}", 
                            retryMessage.getMessage().getId(), 
                            retryMessage.getAttemptCount(), 
                            retryMessage.getUserId());
                } else {
                    // Retry delivery
                    retryMessageDelivery(retryMessage);
                }
                
            } catch (Exception e) {
                log.error("Failed to process retry message: {}", e.getMessage());
            }
        }
    }
    
    /**
     * Retry message delivery
     */
    private void retryMessageDelivery(RetryMessage retryMessage) {
        // Increment attempt count
        retryMessage.setAttemptCount(retryMessage.getAttemptCount() + 1);
        retryMessage.setLastAttemptTime(System.currentTimeMillis());
        
        // Try to deliver again
        if (isUserOnline(retryMessage.getUserId())) {
            // User is now online, try direct delivery
            try {
                // This would typically call the WebSocket service
                log.info("Retrying message delivery for user {}", retryMessage.getUserId());
                // webSocketService.sendMessageToUser(retryMessage.getUserId(), retryMessage.getMessage());
            } catch (Exception e) {
                // If still fails, queue for retry again
                queueRetryMessage(retryMessage);
            }
        } else {
            // User still offline, queue for retry again
            queueRetryMessage(retryMessage);
        }
    }
    
    /**
     * Queue retry message back to retry queue
     */
    private void queueRetryMessage(RetryMessage retryMessage) {
        if (redisTemplate == null) {
            log.warn("Redis not available, cannot queue retry message for user {}", retryMessage.getUserId());
            return;
        }
        
        try {
            String retryKey = RETRY_QUEUE_PREFIX + retryMessage.getUserId();
            String messageJson = objectMapper.writeValueAsString(retryMessage);
            redisTemplate.opsForList().leftPush(retryKey, messageJson);
        } catch (JsonProcessingException e) {
            log.error("Failed to queue retry message: {}", e.getMessage());
        }
    }
    
    /**
     * Move message to failed queue
     */
    private void moveToFailedQueue(RetryMessage retryMessage) {
        if (redisTemplate == null) {
            log.warn("Redis not available, cannot move message to failed queue for user {}", retryMessage.getUserId());
            return;
        }
        
        try {
            String failedKey = FAILED_QUEUE_PREFIX + retryMessage.getUserId();
            String messageJson = objectMapper.writeValueAsString(retryMessage);
            redisTemplate.opsForList().leftPush(failedKey, messageJson);
            redisTemplate.expire(failedKey, 30, TimeUnit.DAYS); // Keep failed messages for 30 days
        } catch (JsonProcessingException e) {
            log.error("Failed to move message to failed queue: {}", e.getMessage());
        }
    }
    
    /**
     * Check if user is online
     */
    private boolean isUserOnline(Long userId) {
        if (redisTemplate == null) {
            log.debug("Redis not available, assuming user {} is offline", userId);
            return false;
        }
        return redisTemplate.opsForSet().isMember("online_users", userId.toString());
    }
    
    /**
     * Deserialize message from JSON
     */
    private MessageDto deserializeMessage(Object messageObj) {
        try {
            return objectMapper.readValue(messageObj.toString(), MessageDto.class);
        } catch (JsonProcessingException e) {
            log.error("Failed to deserialize message: {}", e.getMessage());
            return null;
        }
    }
    
    /**
     * Get queue size for a user
     */
    public long getQueueSize(Long userId) {
        if (redisTemplate == null) {
            log.warn("Redis not available, cannot get queue size for user {}", userId);
            return 0;
        }
        String queueKey = OFFLINE_QUEUE_PREFIX + userId;
        return redisTemplate.opsForList().size(queueKey);
    }
    
    /**
     * Clear queue for a user
     */
    public void clearQueue(Long userId) {
        if (redisTemplate == null) {
            log.warn("Redis not available, cannot clear queue for user {}", userId);
            return;
        }
        String queueKey = OFFLINE_QUEUE_PREFIX + userId;
        redisTemplate.delete(queueKey);
        log.debug("Cleared queue for user {}", userId);
    }
    
    /**
     * Inner class for retry message structure
     */
    public static class RetryMessage {
        private MessageDto message;
        private Long userId;
        private int attemptCount;
        private long lastAttemptTime;
        
        public RetryMessage() {}
        
        public RetryMessage(MessageDto message, Long userId, int attemptCount, long lastAttemptTime) {
            this.message = message;
            this.userId = userId;
            this.attemptCount = attemptCount;
            this.lastAttemptTime = lastAttemptTime;
        }
        
        // Getters and setters
        public MessageDto getMessage() { return message; }
        public void setMessage(MessageDto message) { this.message = message; }
        
        public Long getUserId() { return userId; }
        public void setUserId(Long userId) { this.userId = userId; }
        
        public int getAttemptCount() { return attemptCount; }
        public void setAttemptCount(int attemptCount) { this.attemptCount = attemptCount; }
        
        public long getLastAttemptTime() { return lastAttemptTime; }
        public void setLastAttemptTime(long lastAttemptTime) { this.lastAttemptTime = lastAttemptTime; }
    }
}