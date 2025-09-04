package com.example.imservice.websocket;

import com.example.imservice.dto.MessageDto;
import com.example.imservice.service.MessageFanoutService;
import com.example.imservice.service.MessageQueueService;
import com.example.imservice.service.WebSocketService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

@Component
@Slf4j
public class WebSocketHandler implements org.springframework.web.socket.WebSocketHandler {
    
    @Autowired
    private WebSocketService webSocketService;
    
    @Autowired
    private MessageFanoutService messageFanoutService;
    
    @Autowired
    private MessageQueueService messageQueueService;
    
    @Autowired
    private ObjectMapper objectMapper;
    
    // Store session attributes
    private final ConcurrentHashMap<String, SessionInfo> sessionInfoMap = new ConcurrentHashMap<>();
    
    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        log.info("WebSocket connection established: {}", session.getId());
        
        // Extract user ID from query parameters or headers
        Long userId = extractUserIdFromSession(session);
        if (userId != null) {
            // Add session to WebSocket service
            webSocketService.addSession(userId, session);
            
            // Mark user as online
            messageFanoutService.markUserOnline(userId);
            
            // Store session info
            sessionInfoMap.put(session.getId(), new SessionInfo(userId, System.currentTimeMillis()));
            
            // Send queued messages to the user
            List<MessageDto> queuedMessages = messageQueueService.getQueuedMessages(userId);
            if (!queuedMessages.isEmpty()) {
                log.info("Sending {} queued messages to user {}", queuedMessages.size(), userId);
                for (MessageDto message : queuedMessages) {
                    webSocketService.sendMessageToUser(userId, message);
                }
            }
            
            // Send connection confirmation
            sendConnectionConfirmation(session, userId);
            
        } else {
            log.warn("No user ID found in WebSocket session, closing connection");
            session.close(CloseStatus.BAD_DATA.withReason("User ID required"));
        }
    }
    
    @Override
    public void handleMessage(WebSocketSession session, WebSocketMessage<?> message) throws Exception {
        log.debug("Received WebSocket message from session {}: {}", session.getId(), message.getPayload());
        
        SessionInfo sessionInfo = sessionInfoMap.get(session.getId());
        if (sessionInfo == null) {
            log.warn("No session info found for session {}", session.getId());
            return;
        }
        
        try {
            // Parse incoming message
            String payload = message.getPayload().toString();
            WebSocketHandler.WebSocketMessageDto wsMessage = objectMapper.readValue(payload, WebSocketHandler.WebSocketMessageDto.class);
            
            // Handle different message types
            switch (wsMessage.getType()) {
                case "ping":
                    handlePing(session, sessionInfo.getUserId());
                    break;
                case "typing":
                    handleTypingIndicator(session, sessionInfo.getUserId(), wsMessage);
                    break;
                case "message_read":
                    handleMessageRead(session, sessionInfo.getUserId(), wsMessage);
                    break;
                case "presence_update":
                    handlePresenceUpdate(session, sessionInfo.getUserId(), wsMessage);
                    break;
                default:
                    log.warn("Unknown message type: {}", wsMessage.getType());
            }
            
        } catch (Exception e) {
            log.error("Error handling WebSocket message: {}", e.getMessage());
            sendErrorMessage(session, "Error processing message: " + e.getMessage());
        }
    }
    
    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) throws Exception {
        log.error("WebSocket transport error for session {}: {}", session.getId(), exception.getMessage());
        
        SessionInfo sessionInfo = sessionInfoMap.get(session.getId());
        if (sessionInfo != null) {
            messageFanoutService.markUserOffline(sessionInfo.getUserId());
        }
    }
    
    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus closeStatus) throws Exception {
        log.info("WebSocket connection closed: {} with status: {}", session.getId(), closeStatus);
        
        SessionInfo sessionInfo = sessionInfoMap.remove(session.getId());
        if (sessionInfo != null) {
            // Remove session from WebSocket service
            webSocketService.removeSession(session);
            
            // Mark user as offline
            messageFanoutService.markUserOffline(sessionInfo.getUserId());
            
            log.info("User {} disconnected after {} ms", 
                    sessionInfo.getUserId(), 
                    System.currentTimeMillis() - sessionInfo.getConnectedAt());
        }
    }
    
    @Override
    public boolean supportsPartialMessages() {
        return false;
    }
    
    /**
     * Extract user ID from WebSocket session
     */
    private Long extractUserIdFromSession(WebSocketSession session) {
        try {
            URI uri = session.getUri();
            if (uri != null && uri.getQuery() != null) {
                String query = uri.getQuery();
                String[] params = query.split("&");
                for (String param : params) {
                    String[] keyValue = param.split("=");
                    if (keyValue.length == 2 && "userId".equals(keyValue[0])) {
                        return Long.parseLong(keyValue[1]);
                    }
                }
            }
            
            // Try to get from session attributes
            Object userIdAttr = session.getAttributes().get("userId");
            if (userIdAttr != null) {
                return Long.parseLong(userIdAttr.toString());
            }
            
        } catch (Exception e) {
            log.error("Error extracting user ID from session: {}", e.getMessage());
        }
        
        return null;
    }
    
    /**
     * Handle ping message
     */
    private void handlePing(WebSocketSession session, Long userId) throws IOException {
        // Send pong response
        WebSocketResponse pong = new WebSocketResponse("pong", System.currentTimeMillis());
        String pongJson = objectMapper.writeValueAsString(pong);
        session.sendMessage(new TextMessage(pongJson));
        
        log.debug("Sent pong to user {}", userId);
    }
    
    /**
     * Handle typing indicator
     */
    private void handleTypingIndicator(WebSocketSession session, Long userId, WebSocketMessageDto wsMessage) {
        try {
            Long conversationId = Long.parseLong(wsMessage.getData().get("conversationId").toString());
            Boolean isTyping = Boolean.parseBoolean(wsMessage.getData().get("isTyping").toString());
            
            webSocketService.sendTypingIndicator(conversationId, userId, isTyping);
            
        } catch (Exception e) {
            log.error("Error handling typing indicator: {}", e.getMessage());
        }
    }
    
    /**
     * Handle message read notification
     */
    private void handleMessageRead(WebSocketSession session, Long userId, WebSocketMessageDto wsMessage) {
        try {
            Long messageId = Long.parseLong(wsMessage.getData().get("messageId").toString());
            
            // This would typically update message status in database
            log.debug("Message {} marked as read by user {}", messageId, userId);
            
        } catch (Exception e) {
            log.error("Error handling message read: {}", e.getMessage());
        }
    }
    
    /**
     * Handle presence update
     */
    private void handlePresenceUpdate(WebSocketSession session, Long userId, WebSocketMessageDto wsMessage) {
        try {
            String status = wsMessage.getData().get("status").toString();
            
            webSocketService.sendPresenceUpdate(userId, status);
            
        } catch (Exception e) {
            log.error("Error handling presence update: {}", e.getMessage());
        }
    }
    
    /**
     * Send connection confirmation
     */
    private void sendConnectionConfirmation(WebSocketSession session, Long userId) throws IOException {
        WebSocketResponse confirmation = new WebSocketResponse("connection_confirmed", userId);
        String confirmationJson = objectMapper.writeValueAsString(confirmation);
        session.sendMessage(new TextMessage(confirmationJson));
    }
    
    /**
     * Send error message
     */
    private void sendErrorMessage(WebSocketSession session, String errorMessage) {
        try {
            WebSocketResponse error = new WebSocketResponse("error", errorMessage);
            String errorJson = objectMapper.writeValueAsString(error);
            session.sendMessage(new TextMessage(errorJson));
        } catch (IOException e) {
            log.error("Failed to send error message: {}", e.getMessage());
        }
    }
    
    /**
     * Session info class
     */
    private static class SessionInfo {
        private final Long userId;
        private final long connectedAt;
        
        public SessionInfo(Long userId, long connectedAt) {
            this.userId = userId;
            this.connectedAt = connectedAt;
        }
        
        public Long getUserId() { return userId; }
        public long getConnectedAt() { return connectedAt; }
    }
    
    /**
     * WebSocket message class
     */
    public static class WebSocketMessageDto {
        private String type;
        private java.util.Map<String, Object> data;
        
        public WebSocketMessageDto() {}
        
        public String getType() { return type; }
        public void setType(String type) { this.type = type; }
        
        public java.util.Map<String, Object> getData() { return data; }
        public void setData(java.util.Map<String, Object> data) { this.data = data; }
    }
    
    /**
     * WebSocket response class
     */
    public static class WebSocketResponse {
        private String type;
        private Object data;
        private long timestamp;
        
        public WebSocketResponse(String type, Object data) {
            this.type = type;
            this.data = data;
            this.timestamp = System.currentTimeMillis();
        }
        
        public String getType() { return type; }
        public Object getData() { return data; }
        public long getTimestamp() { return timestamp; }
    }
}