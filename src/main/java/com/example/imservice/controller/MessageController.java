package com.example.imservice.controller;

import com.example.imservice.dto.MessageDto;
import com.example.imservice.service.MessageService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/messages")
@Slf4j
public class MessageController {
    
    @Autowired
    private MessageService messageService;
    
    /**
     * Send a new message
     */
    @PostMapping
    public ResponseEntity<MessageDto> sendMessage(@Valid @RequestBody MessageDto messageDto) {
        log.info("Sending message from user {} to conversation {}", 
                messageDto.getSenderId(), messageDto.getConversationId());
        
        MessageDto sentMessage = messageService.sendMessage(messageDto);
        return ResponseEntity.ok(sentMessage);
    }
    
    /**
     * Get messages for a conversation with pagination
     */
    @GetMapping("/conversation/{conversationId}")
    public ResponseEntity<Page<MessageDto>> getConversationMessages(
            @PathVariable Long conversationId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        
        log.debug("Getting messages for conversation {} (page: {}, size: {})", conversationId, page, size);
        
        Pageable pageable = PageRequest.of(page, size);
        Page<MessageDto> messages = messageService.getConversationMessages(conversationId, pageable);
        
        return ResponseEntity.ok(messages);
    }
    
    /**
     * Get recent messages since a specific time
     */
    @GetMapping("/conversation/{conversationId}/recent")
    public ResponseEntity<List<MessageDto>> getRecentMessages(
            @PathVariable Long conversationId,
            @RequestParam String since) {
        
        log.debug("Getting recent messages for conversation {} since {}", conversationId, since);
        
        LocalDateTime sinceDateTime = LocalDateTime.parse(since);
        List<MessageDto> messages = messageService.getRecentMessages(conversationId, sinceDateTime);
        
        return ResponseEntity.ok(messages);
    }
    
    /**
     * Mark message as delivered
     */
    @PutMapping("/{messageId}/delivered")
    public ResponseEntity<Void> markMessageAsDelivered(@PathVariable Long messageId) {
        log.debug("Marking message {} as delivered", messageId);
        
        messageService.markMessageAsDelivered(messageId);
        return ResponseEntity.ok().build();
    }
    
    /**
     * Mark message as read
     */
    @PutMapping("/{messageId}/read")
    public ResponseEntity<Void> markMessageAsRead(@PathVariable Long messageId) {
        log.debug("Marking message {} as read", messageId);
        
        messageService.markMessageAsRead(messageId);
        return ResponseEntity.ok().build();
    }
    
    /**
     * Mark all messages in conversation as read for a user
     */
    @PutMapping("/conversation/{conversationId}/read")
    public ResponseEntity<Void> markConversationAsRead(
            @PathVariable Long conversationId,
            @RequestParam Long userId) {
        
        log.debug("Marking all messages in conversation {} as read for user {}", conversationId, userId);
        
        messageService.markConversationAsRead(conversationId, userId);
        return ResponseEntity.ok().build();
    }
    
    /**
     * Get unread message count for a user
     */
    @GetMapping("/unread/count")
    public ResponseEntity<Long> getUnreadMessageCount(@RequestParam Long userId) {
        log.debug("Getting unread message count for user {}", userId);
        
        long count = messageService.getUnreadMessageCount(userId);
        return ResponseEntity.ok(count);
    }
    
    /**
     * Get unread messages for a user
     */
    @GetMapping("/unread")
    public ResponseEntity<List<MessageDto>> getUnreadMessages(@RequestParam Long userId) {
        log.debug("Getting unread messages for user {}", userId);
        
        List<MessageDto> messages = messageService.getUnreadMessages(userId);
        return ResponseEntity.ok(messages);
    }
    
    /**
     * Search messages in a conversation
     */
    @GetMapping("/conversation/{conversationId}/search")
    public ResponseEntity<List<MessageDto>> searchMessages(
            @PathVariable Long conversationId,
            @RequestParam String query) {
        
        log.debug("Searching messages in conversation {} with query: {}", conversationId, query);
        
        List<MessageDto> messages = messageService.searchMessages(conversationId, query);
        return ResponseEntity.ok(messages);
    }
    
    /**
     * Edit a message
     */
    @PutMapping("/{messageId}")
    public ResponseEntity<MessageDto> editMessage(
            @PathVariable Long messageId,
            @RequestParam String content,
            @RequestParam Long userId) {
        
        log.info("Editing message {} by user {}", messageId, userId);
        
        MessageDto editedMessage = messageService.editMessage(messageId, content, userId);
        return ResponseEntity.ok(editedMessage);
    }
    
    /**
     * Delete a message
     */
    @DeleteMapping("/{messageId}")
    public ResponseEntity<Void> deleteMessage(
            @PathVariable Long messageId,
            @RequestParam Long userId) {
        
        log.info("Deleting message {} by user {}", messageId, userId);
        
        messageService.deleteMessage(messageId, userId);
        return ResponseEntity.ok().build();
    }
    
    /**
     * Get message statistics for a conversation
     */
    @GetMapping("/conversation/{conversationId}/statistics")
    public ResponseEntity<MessageService.MessageStatistics> getMessageStatistics(
            @PathVariable Long conversationId) {
        
        log.debug("Getting message statistics for conversation {}", conversationId);
        
        MessageService.MessageStatistics statistics = messageService.getMessageStatistics(conversationId);
        return ResponseEntity.ok(statistics);
    }
    
    /**
     * Exception handler for validation errors
     */
    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<ErrorResponse> handleRuntimeException(RuntimeException e) {
        log.error("Runtime exception in MessageController: {}", e.getMessage());
        return ResponseEntity.badRequest().body(new ErrorResponse(e.getMessage()));
    }
    
    /**
     * Error response class
     */
    public static class ErrorResponse {
        private String message;
        private long timestamp;
        
        public ErrorResponse(String message) {
            this.message = message;
            this.timestamp = System.currentTimeMillis();
        }
        
        public String getMessage() { return message; }
        public long getTimestamp() { return timestamp; }
    }
}