package com.example.imservice.service;

import com.example.imservice.dto.MessageDto;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * WebSocket Service - Manages real-time message delivery
 */
@Service
@Slf4j
public class WebSocketService {
    
    @Autowired
    private ObjectMapper objectMapper;
    
    // Store active WebSocket sessions by user ID
    private final ConcurrentHashMap<Long, CopyOnWriteArraySet<WebSocketSession>> userSessions = new ConcurrentHashMap<>();
    
    // Store session to user mapping
    private final ConcurrentHashMap<String, Long> sessionUserMap = new ConcurrentHashMap<>();
    
    /**
     * Add a WebSocket session for a user
     */
    public void addSession(Long userId, WebSocketSession session) {
        userSessions.computeIfAbsent(userId, k -> new CopyOnWriteArraySet<>()).add(session);
        sessionUserMap.put(session.getId(), userId);
        log.info("Added WebSocket session for user {}: {}", userId, session.getId());
    }
    
    /**
     * Remove a WebSocket session
     */
    public void removeSession(WebSocketSession session) {
        Long userId = sessionUserMap.remove(session.getId());
        if (userId != null) {
            CopyOnWriteArraySet<WebSocketSession> sessions = userSessions.get(userId);
            if (sessions != null) {
                sessions.remove(session);
                if (sessions.isEmpty()) {
                    userSessions.remove(userId);
                }
            }
            log.info("Removed WebSocket session for user {}: {}", userId, session.getId());
        }
    }
    
    /**
     * Send message to a specific user
     */
    public void sendMessageToUser(Long userId, MessageDto message) {
        CopyOnWriteArraySet<WebSocketSession> sessions = userSessions.get(userId);
        if (sessions == null || sessions.isEmpty()) {
            log.debug("No active sessions found for user {}", userId);
            return;
        }
        
        try {
            String messageJson = objectMapper.writeValueAsString(message);
            TextMessage textMessage = new TextMessage(messageJson);
            
            // Send to all sessions of the user (multiple devices support)
            sessions.removeIf(session -> {
                try {
                    if (session.isOpen()) {
                        session.sendMessage(textMessage);
                        return false; // Keep the session
                    } else {
                        log.debug("Removing closed session: {}", session.getId());
                        return true; // Remove closed session
                    }
                } catch (IOException e) {
                    log.error("Failed to send message to session {}: {}", session.getId(), e.getMessage());
                    return true; // Remove failed session
                }
            });
            
            log.debug("Message sent to user {} via {} sessions", userId, sessions.size());
            
        } catch (Exception e) {
            log.error("Failed to send message to user {}: {}", userId, e.getMessage());
        }
    }
    
    /**
     * Send message to multiple users
     */
    public void sendMessageToUsers(java.util.Set<Long> userIds, MessageDto message) {
        userIds.parallelStream().forEach(userId -> sendMessageToUser(userId, message));
    }
    
    /**
     * Broadcast message to all connected users
     */
    public void broadcastMessage(MessageDto message) {
        try {
            String messageJson = objectMapper.writeValueAsString(message);
            TextMessage textMessage = new TextMessage(messageJson);
            
            userSessions.values().parallelStream().forEach(sessions -> {
                sessions.removeIf(session -> {
                    try {
                        if (session.isOpen()) {
                            session.sendMessage(textMessage);
                            return false;
                        } else {
                            return true; // Remove closed session
                        }
                    } catch (IOException e) {
                        log.error("Failed to broadcast message to session {}: {}", session.getId(), e.getMessage());
                        return true; // Remove failed session
                    }
                });
            });
            
            log.debug("Message broadcasted to all connected users");
            
        } catch (Exception e) {
            log.error("Failed to broadcast message: {}", e.getMessage());
        }
    }
    
    /**
     * Check if user has active sessions
     */
    public boolean isUserConnected(Long userId) {
        CopyOnWriteArraySet<WebSocketSession> sessions = userSessions.get(userId);
        return sessions != null && !sessions.isEmpty() && 
               sessions.stream().anyMatch(WebSocketSession::isOpen);
    }
    
    /**
     * Get number of active sessions for a user
     */
    public int getActiveSessionCount(Long userId) {
        CopyOnWriteArraySet<WebSocketSession> sessions = userSessions.get(userId);
        if (sessions == null) {
            return 0;
        }
        return (int) sessions.stream().filter(WebSocketSession::isOpen).count();
    }
    
    /**
     * Get total number of connected users
     */
    public int getConnectedUserCount() {
        return (int) userSessions.entrySet().stream()
                .filter(entry -> entry.getValue().stream().anyMatch(WebSocketSession::isOpen))
                .count();
    }
    
    /**
     * Get total number of active sessions
     */
    public int getTotalActiveSessionCount() {
        return userSessions.values().stream()
                .mapToInt(sessions -> (int) sessions.stream().filter(WebSocketSession::isOpen).count())
                .sum();
    }
    
    /**
     * Send typing indicator to conversation participants
     */
    public void sendTypingIndicator(Long conversationId, Long userId, boolean isTyping) {
        TypingIndicator indicator = new TypingIndicator(conversationId, userId, isTyping);
        
        try {
            String indicatorJson = objectMapper.writeValueAsString(indicator);
            TextMessage message = new TextMessage(indicatorJson);
            
            // This would typically involve getting conversation participants
            // and sending to all except the sender
            log.debug("Typing indicator sent for user {} in conversation {}: {}", userId, conversationId, isTyping);
            
        } catch (Exception e) {
            log.error("Failed to send typing indicator: {}", e.getMessage());
        }
    }
    
    /**
     * Send presence update to user's contacts
     */
    public void sendPresenceUpdate(Long userId, String status) {
        PresenceUpdate update = new PresenceUpdate(userId, status, System.currentTimeMillis());
        
        try {
            String updateJson = objectMapper.writeValueAsString(update);
            TextMessage message = new TextMessage(updateJson);
            
            // This would typically involve getting user's contacts
            // and sending presence update to them
            log.debug("Presence update sent for user {}: {}", userId, status);
            
        } catch (Exception e) {
            log.error("Failed to send presence update: {}", e.getMessage());
        }
    }
    
    /**
     * Clean up closed sessions periodically
     */
    public void cleanupClosedSessions() {
        userSessions.entrySet().removeIf(entry -> {
            entry.getValue().removeIf(session -> !session.isOpen());
            return entry.getValue().isEmpty();
        });
        
        // Clean up session-user mapping
        sessionUserMap.entrySet().removeIf(entry -> {
            Long userId = entry.getValue();
            CopyOnWriteArraySet<WebSocketSession> sessions = userSessions.get(userId);
            return sessions == null || sessions.stream().noneMatch(s -> s.getId().equals(entry.getKey()));
        });
        
        log.debug("Cleaned up closed WebSocket sessions");
    }
    
    /**
     * Get user ID from session
     */
    public Long getUserIdFromSession(WebSocketSession session) {
        return sessionUserMap.get(session.getId());
    }
    
    // Inner classes for different message types
    public static class TypingIndicator {
        private Long conversationId;
        private Long userId;
        private boolean isTyping;
        private String type = "typing_indicator";
        
        public TypingIndicator(Long conversationId, Long userId, boolean isTyping) {
            this.conversationId = conversationId;
            this.userId = userId;
            this.isTyping = isTyping;
        }
        
        // Getters
        public Long getConversationId() { return conversationId; }
        public Long getUserId() { return userId; }
        public boolean isTyping() { return isTyping; }
        public String getType() { return type; }
    }
    
    public static class PresenceUpdate {
        private Long userId;
        private String status;
        private long timestamp;
        private String type = "presence_update";
        
        public PresenceUpdate(Long userId, String status, long timestamp) {
            this.userId = userId;
            this.status = status;
            this.timestamp = timestamp;
        }
        
        // Getters
        public Long getUserId() { return userId; }
        public String getStatus() { return status; }
        public long getTimestamp() { return timestamp; }
        public String getType() { return type; }
    }
}