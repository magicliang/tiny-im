package com.example.imservice.service;

import com.example.imservice.dto.ConversationDto;
import com.example.imservice.dto.UserDto;
import com.example.imservice.entity.Conversation;
import com.example.imservice.entity.User;
import com.example.imservice.repository.ConversationRepository;
import com.example.imservice.repository.MessageRepository;
import com.example.imservice.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Slf4j
@Transactional
public class ConversationService {
    
    @Autowired
    private ConversationRepository conversationRepository;
    
    @Autowired
    private UserRepository userRepository;
    
    @Autowired
    private MessageRepository messageRepository;
    
    /**
     * Create a direct conversation between two users
     */
    public ConversationDto createDirectConversation(Long user1Id, Long user2Id) {
        log.info("Creating direct conversation between users {} and {}", user1Id, user2Id);
        
        // Check if conversation already exists
        Optional<Conversation> existingConversation = conversationRepository.findDirectConversation(user1Id, user2Id);
        if (existingConversation.isPresent()) {
            log.info("Direct conversation already exists: {}", existingConversation.get().getId());
            return convertToDto(existingConversation.get());
        }
        
        // Get users
        User user1 = userRepository.findById(user1Id)
                .orElseThrow(() -> new RuntimeException("User1 not found"));
        User user2 = userRepository.findById(user2Id)
                .orElseThrow(() -> new RuntimeException("User2 not found"));
        
        // Create conversation
        Conversation conversation = new Conversation();
        conversation.setName(user1.getUsername() + " & " + user2.getUsername());
        conversation.setType(Conversation.ConversationType.DIRECT);
        conversation.setCreatedBy(user1Id);
        
        Set<User> participants = new HashSet<>();
        participants.add(user1);
        participants.add(user2);
        conversation.setParticipants(participants);
        
        conversation = conversationRepository.save(conversation);
        
        log.info("Direct conversation created: {}", conversation.getId());
        return convertToDto(conversation);
    }
    
    /**
     * Create a group conversation
     */
    public ConversationDto createGroupConversation(String name, Long creatorId, Set<Long> participantIds) {
        log.info("Creating group conversation '{}' by user {} with {} participants", 
                name, creatorId, participantIds.size());
        
        // Validate creator
        User creator = userRepository.findById(creatorId)
                .orElseThrow(() -> new RuntimeException("Creator not found"));
        
        // Get participants
        List<User> participants = userRepository.findAllById(participantIds);
        if (participants.size() != participantIds.size()) {
            throw new RuntimeException("Some participants not found");
        }
        
        // Add creator to participants if not already included
        if (!participantIds.contains(creatorId)) {
            participants.add(creator);
        }
        
        // Create conversation
        Conversation conversation = new Conversation();
        conversation.setName(name);
        conversation.setType(Conversation.ConversationType.GROUP);
        conversation.setCreatedBy(creatorId);
        conversation.setParticipants(new HashSet<>(participants));
        
        conversation = conversationRepository.save(conversation);
        
        log.info("Group conversation created: {}", conversation.getId());
        return convertToDto(conversation);
    }
    
    /**
     * Get conversations for a user
     */
    @Transactional(readOnly = true)
    public List<ConversationDto> getUserConversations(Long userId) {
        log.debug("Getting conversations for user {}", userId);
        
        List<Conversation> conversations = conversationRepository.findByParticipantId(userId);
        return conversations.stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }
    
    /**
     * Get conversation by ID
     */
    @Transactional(readOnly = true)
    public ConversationDto getConversation(Long conversationId, Long userId) {
        log.debug("Getting conversation {} for user {}", conversationId, userId);
        
        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new RuntimeException("Conversation not found"));
        
        // Check if user is a participant
        boolean isParticipant = conversation.getParticipants().stream()
                .anyMatch(user -> user.getId().equals(userId));
        
        if (!isParticipant) {
            throw new RuntimeException("User is not a participant in this conversation");
        }
        
        return convertToDto(conversation);
    }
    
    /**
     * Add participants to a group conversation
     */
    public ConversationDto addParticipants(Long conversationId, Set<Long> participantIds, Long requesterId) {
        log.info("Adding {} participants to conversation {} by user {}", 
                participantIds.size(), conversationId, requesterId);
        
        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new RuntimeException("Conversation not found"));
        
        // Check if it's a group conversation
        if (conversation.getType() != Conversation.ConversationType.GROUP) {
            throw new RuntimeException("Can only add participants to group conversations");
        }
        
        // Check if requester is a participant
        boolean isParticipant = conversation.getParticipants().stream()
                .anyMatch(user -> user.getId().equals(requesterId));
        
        if (!isParticipant) {
            throw new RuntimeException("Only participants can add new members");
        }
        
        // Get new participants
        List<User> newParticipants = userRepository.findAllById(participantIds);
        if (newParticipants.size() != participantIds.size()) {
            throw new RuntimeException("Some users not found");
        }
        
        // Add new participants
        conversation.getParticipants().addAll(newParticipants);
        conversation = conversationRepository.save(conversation);
        
        log.info("Added {} participants to conversation {}", newParticipants.size(), conversationId);
        return convertToDto(conversation);
    }
    
    /**
     * Remove participant from a group conversation
     */
    public ConversationDto removeParticipant(Long conversationId, Long participantId, Long requesterId) {
        log.info("Removing participant {} from conversation {} by user {}", 
                participantId, conversationId, requesterId);
        
        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new RuntimeException("Conversation not found"));
        
        // Check if it's a group conversation
        if (conversation.getType() != Conversation.ConversationType.GROUP) {
            throw new RuntimeException("Can only remove participants from group conversations");
        }
        
        // Check permissions (creator or self-removal)
        if (!conversation.getCreatedBy().equals(requesterId) && !participantId.equals(requesterId)) {
            throw new RuntimeException("Only conversation creator or the user themselves can remove participants");
        }
        
        // Remove participant
        conversation.getParticipants().removeIf(user -> user.getId().equals(participantId));
        conversation = conversationRepository.save(conversation);
        
        log.info("Removed participant {} from conversation {}", participantId, conversationId);
        return convertToDto(conversation);
    }
    
    /**
     * Update conversation name
     */
    public ConversationDto updateConversationName(Long conversationId, String newName, Long requesterId) {
        log.info("Updating conversation {} name to '{}' by user {}", conversationId, newName, requesterId);
        
        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new RuntimeException("Conversation not found"));
        
        // Check if requester is a participant
        boolean isParticipant = conversation.getParticipants().stream()
                .anyMatch(user -> user.getId().equals(requesterId));
        
        if (!isParticipant) {
            throw new RuntimeException("Only participants can update conversation name");
        }
        
        conversation.setName(newName);
        conversation = conversationRepository.save(conversation);
        
        log.info("Updated conversation {} name", conversationId);
        return convertToDto(conversation);
    }
    
    /**
     * Delete conversation
     */
    public void deleteConversation(Long conversationId, Long requesterId) {
        log.info("Deleting conversation {} by user {}", conversationId, requesterId);
        
        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new RuntimeException("Conversation not found"));
        
        // Check if requester is the creator
        if (!conversation.getCreatedBy().equals(requesterId)) {
            throw new RuntimeException("Only conversation creator can delete the conversation");
        }
        
        conversationRepository.delete(conversation);
        log.info("Deleted conversation {}", conversationId);
    }
    
    /**
     * Search group conversations by name
     */
    @Transactional(readOnly = true)
    public List<ConversationDto> searchGroupConversations(String name) {
        log.debug("Searching group conversations with name: {}", name);
        
        List<Conversation> conversations = conversationRepository.findGroupConversationsByName(name);
        return conversations.stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }
    
    /**
     * Get conversation statistics
     */
    @Transactional(readOnly = true)
    public ConversationStatistics getConversationStatistics(Long conversationId) {
        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new RuntimeException("Conversation not found"));
        
        long messageCount = messageRepository.countMessagesByConversation(conversationId);
        
        return new ConversationStatistics(
                conversationId,
                conversation.getParticipantCount(),
                messageCount,
                conversation.getCreatedAt(),
                conversation.getLastMessageAt()
        );
    }
    
    /**
     * Convert Conversation entity to DTO
     */
    private ConversationDto convertToDto(Conversation conversation) {
        ConversationDto dto = new ConversationDto();
        dto.setId(conversation.getId());
        dto.setName(conversation.getName());
        dto.setType(conversation.getType());
        dto.setCreatedBy(conversation.getCreatedBy());
        dto.setCreatedAt(conversation.getCreatedAt());
        dto.setLastMessageAt(conversation.getLastMessageAt());
        dto.setParticipantCount(conversation.getParticipantCount());
        
        // Convert participants to DTOs
        List<UserDto> participantDtos = conversation.getParticipants().stream()
                .map(this::convertUserToDto)
                .collect(Collectors.toList());
        dto.setParticipants(participantDtos);
        
        return dto;
    }
    
    /**
     * Convert User entity to DTO
     */
    private UserDto convertUserToDto(User user) {
        return new UserDto(
                user.getId(),
                user.getUsername(),
                user.getDisplayName(),
                user.getAvatarUrl(),
                user.getStatus()
        );
    }
    
    /**
     * Conversation statistics inner class
     */
    public static class ConversationStatistics {
        private Long conversationId;
        private int participantCount;
        private long messageCount;
        private LocalDateTime createdAt;
        private LocalDateTime lastMessageAt;
        
        public ConversationStatistics(Long conversationId, int participantCount, long messageCount, 
                                    LocalDateTime createdAt, LocalDateTime lastMessageAt) {
            this.conversationId = conversationId;
            this.participantCount = participantCount;
            this.messageCount = messageCount;
            this.createdAt = createdAt;
            this.lastMessageAt = lastMessageAt;
        }
        
        // Getters
        public Long getConversationId() { return conversationId; }
        public int getParticipantCount() { return participantCount; }
        public long getMessageCount() { return messageCount; }
        public LocalDateTime getCreatedAt() { return createdAt; }
        public LocalDateTime getLastMessageAt() { return lastMessageAt; }
    }
}