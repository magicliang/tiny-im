package com.example.imservice.controller;

import com.example.imservice.dto.ConversationDto;
import com.example.imservice.service.ConversationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/conversations")
@Slf4j
public class ConversationController {
    
    @Autowired
    private ConversationService conversationService;
    
    /**
     * Create a direct conversation between two users
     */
    @PostMapping("/direct")
    public ResponseEntity<ConversationDto> createDirectConversation(
            @RequestParam Long user1Id,
            @RequestParam Long user2Id) {
        
        log.info("Creating direct conversation between users {} and {}", user1Id, user2Id);
        
        ConversationDto conversation = conversationService.createDirectConversation(user1Id, user2Id);
        return ResponseEntity.ok(conversation);
    }
    
    /**
     * Create a group conversation
     */
    @PostMapping("/group")
    public ResponseEntity<ConversationDto> createGroupConversation(
            @Valid @RequestBody ConversationDto.CreateGroupRequest request,
            @RequestParam Long creatorId) {
        
        log.info("Creating group conversation '{}' by user {} with {} participants", 
                request.getName(), creatorId, request.getParticipantIds().size());
        
        ConversationDto conversation = conversationService.createGroupConversation(
                request.getName(), creatorId, request.getParticipantIds());
        
        return ResponseEntity.ok(conversation);
    }
    
    /**
     * Get conversations for a user
     */
    @GetMapping("/user/{userId}")
    public ResponseEntity<List<ConversationDto>> getUserConversations(@PathVariable Long userId) {
        log.debug("Getting conversations for user {}", userId);
        
        List<ConversationDto> conversations = conversationService.getUserConversations(userId);
        return ResponseEntity.ok(conversations);
    }
    
    /**
     * Get conversation by ID
     */
    @GetMapping("/{conversationId}")
    public ResponseEntity<ConversationDto> getConversation(
            @PathVariable Long conversationId,
            @RequestParam Long userId) {
        
        log.debug("Getting conversation {} for user {}", conversationId, userId);
        
        ConversationDto conversation = conversationService.getConversation(conversationId, userId);
        return ResponseEntity.ok(conversation);
    }
    
    /**
     * Add participants to a group conversation
     */
    @PostMapping("/{conversationId}/participants")
    public ResponseEntity<ConversationDto> addParticipants(
            @PathVariable Long conversationId,
            @Valid @RequestBody ConversationDto.AddParticipantsRequest request,
            @RequestParam Long requesterId) {
        
        log.info("Adding {} participants to conversation {} by user {}", 
                request.getParticipantIds().size(), conversationId, requesterId);
        
        ConversationDto conversation = conversationService.addParticipants(
                conversationId, request.getParticipantIds(), requesterId);
        
        return ResponseEntity.ok(conversation);
    }
    
    /**
     * Remove participant from a group conversation
     */
    @DeleteMapping("/{conversationId}/participants/{participantId}")
    public ResponseEntity<ConversationDto> removeParticipant(
            @PathVariable Long conversationId,
            @PathVariable Long participantId,
            @RequestParam Long requesterId) {
        
        log.info("Removing participant {} from conversation {} by user {}", 
                participantId, conversationId, requesterId);
        
        ConversationDto conversation = conversationService.removeParticipant(
                conversationId, participantId, requesterId);
        
        return ResponseEntity.ok(conversation);
    }
    
    /**
     * Update conversation name
     */
    @PutMapping("/{conversationId}/name")
    public ResponseEntity<ConversationDto> updateConversationName(
            @PathVariable Long conversationId,
            @RequestParam String name,
            @RequestParam Long requesterId) {
        
        log.info("Updating conversation {} name to '{}' by user {}", conversationId, name, requesterId);
        
        ConversationDto conversation = conversationService.updateConversationName(
                conversationId, name, requesterId);
        
        return ResponseEntity.ok(conversation);
    }
    
    /**
     * Delete conversation
     */
    @DeleteMapping("/{conversationId}")
    public ResponseEntity<Void> deleteConversation(
            @PathVariable Long conversationId,
            @RequestParam Long requesterId) {
        
        log.info("Deleting conversation {} by user {}", conversationId, requesterId);
        
        conversationService.deleteConversation(conversationId, requesterId);
        return ResponseEntity.ok().build();
    }
    
    /**
     * Search group conversations by name
     */
    @GetMapping("/search")
    public ResponseEntity<List<ConversationDto>> searchGroupConversations(@RequestParam String name) {
        log.debug("Searching group conversations with name: {}", name);
        
        List<ConversationDto> conversations = conversationService.searchGroupConversations(name);
        return ResponseEntity.ok(conversations);
    }
    
    /**
     * Get conversation statistics
     */
    @GetMapping("/{conversationId}/statistics")
    public ResponseEntity<ConversationService.ConversationStatistics> getConversationStatistics(
            @PathVariable Long conversationId) {
        
        log.debug("Getting statistics for conversation {}", conversationId);
        
        ConversationService.ConversationStatistics statistics = 
                conversationService.getConversationStatistics(conversationId);
        
        return ResponseEntity.ok(statistics);
    }
    
    /**
     * Exception handler for validation errors
     */
    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<ErrorResponse> handleRuntimeException(RuntimeException e) {
        log.error("Runtime exception in ConversationController: {}", e.getMessage());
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