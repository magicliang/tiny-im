package com.example.imservice.service;

import com.example.imservice.dto.MessageDto;
import com.example.imservice.entity.Conversation;
import com.example.imservice.entity.Message;
import com.example.imservice.entity.User;
import com.example.imservice.repository.ConversationRepository;
import com.example.imservice.repository.MessageRepository;
import com.example.imservice.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@Slf4j
@Transactional
public class MessageService {
    
    @Autowired
    private MessageRepository messageRepository;
    
    @Autowired
    private UserRepository userRepository;
    
    @Autowired
    private ConversationRepository conversationRepository;
    
    @Autowired
    private MessageFanoutService messageFanoutService;
    
    /**
     * Send a new message
     */
    public MessageDto sendMessage(MessageDto messageDto) {
        log.info("Sending message from user {} to conversation {}", 
                messageDto.getSenderId(), messageDto.getConversationId());
        
        // Validate sender
        User sender = userRepository.findById(messageDto.getSenderId())
                .orElseThrow(() -> new RuntimeException("Sender not found"));
        
        // Validate conversation
        Conversation conversation = conversationRepository.findById(messageDto.getConversationId())
                .orElseThrow(() -> new RuntimeException("Conversation not found"));
        
        // Check if sender is participant in the conversation
        if (!conversation.getParticipants().contains(sender)) {
            throw new RuntimeException("User is not a participant in this conversation");
        }
        
        // Create message entity
        Message message = new Message();
        message.setContent(messageDto.getContent());
        message.setType(messageDto.getType());
        message.setSender(sender);
        message.setConversation(conversation);
        message.setStatus(Message.MessageStatus.SENT);
        
        // Set receiver for direct messages
        if (conversation.getType() == Conversation.ConversationType.DIRECT && messageDto.getReceiverId() != null) {
            User receiver = userRepository.findById(messageDto.getReceiverId())
                    .orElseThrow(() -> new RuntimeException("Receiver not found"));
            message.setReceiver(receiver);
        }
        
        // Save message
        message = messageRepository.save(message);
        
        // Update conversation's last message time
        conversation.setLastMessageAt(LocalDateTime.now());
        conversationRepository.save(conversation);
        
        // Convert to DTO
        MessageDto savedMessageDto = convertToDto(message);
        
        // Fanout message to participants (async)
        messageFanoutService.fanoutMessage(savedMessageDto, conversation);
        
        log.info("Message {} sent successfully", message.getId());
        return savedMessageDto;
    }
    
    /**
     * Get messages for a conversation with pagination
     */
    @Transactional(readOnly = true)
    public Page<MessageDto> getConversationMessages(Long conversationId, Pageable pageable) {
        log.debug("Getting messages for conversation {} with pagination", conversationId);
        
        Page<Message> messages = messageRepository.findByConversationIdOrderBySentAtDesc(conversationId, pageable);
        return messages.map(this::convertToDto);
    }
    
    /**
     * Get recent messages since a specific time
     */
    @Transactional(readOnly = true)
    public List<MessageDto> getRecentMessages(Long conversationId, LocalDateTime since) {
        log.debug("Getting recent messages for conversation {} since {}", conversationId, since);
        
        List<Message> messages = messageRepository.findRecentMessages(conversationId, since);
        return messages.stream().map(this::convertToDto).collect(Collectors.toList());
    }
    
    /**
     * Mark message as delivered
     */
    public void markMessageAsDelivered(Long messageId) {
        log.debug("Marking message {} as delivered", messageId);
        
        Optional<Message> messageOpt = messageRepository.findById(messageId);
        if (messageOpt.isPresent()) {
            Message message = messageOpt.get();
            message.markAsDelivered();
            messageRepository.save(message);
        }
    }
    
    /**
     * Mark message as read
     */
    public void markMessageAsRead(Long messageId) {
        log.debug("Marking message {} as read", messageId);
        
        Optional<Message> messageOpt = messageRepository.findById(messageId);
        if (messageOpt.isPresent()) {
            Message message = messageOpt.get();
            message.markAsRead();
            messageRepository.save(message);
        }
    }
    
    /**
     * Mark all messages in conversation as read for a user
     */
    public void markConversationAsRead(Long conversationId, Long userId) {
        log.debug("Marking all messages in conversation {} as read for user {}", conversationId, userId);
        
        List<Message> unreadMessages = messageRepository.findUnreadMessages(userId);
        unreadMessages.stream()
                .filter(msg -> msg.getConversation().getId().equals(conversationId))
                .forEach(msg -> {
                    msg.markAsRead();
                    messageRepository.save(msg);
                });
    }
    
    /**
     * Get unread message count for a user
     */
    @Transactional(readOnly = true)
    public long getUnreadMessageCount(Long userId) {
        return messageRepository.countUnreadMessages(userId);
    }
    
    /**
     * Get unread messages for a user
     */
    @Transactional(readOnly = true)
    public List<MessageDto> getUnreadMessages(Long userId) {
        log.debug("Getting unread messages for user {}", userId);
        
        List<Message> unreadMessages = messageRepository.findUnreadMessages(userId);
        return unreadMessages.stream().map(this::convertToDto).collect(Collectors.toList());
    }
    
    /**
     * Search messages in a conversation
     */
    @Transactional(readOnly = true)
    public List<MessageDto> searchMessages(Long conversationId, String query) {
        log.debug("Searching messages in conversation {} with query: {}", conversationId, query);
        
        List<Message> messages = messageRepository.searchMessagesInConversation(conversationId, query);
        return messages.stream().map(this::convertToDto).collect(Collectors.toList());
    }
    
    /**
     * Edit a message
     */
    public MessageDto editMessage(Long messageId, String newContent, Long userId) {
        log.info("Editing message {} by user {}", messageId, userId);
        
        Message message = messageRepository.findById(messageId)
                .orElseThrow(() -> new RuntimeException("Message not found"));
        
        // Check if user is the sender
        if (!message.getSender().getId().equals(userId)) {
            throw new RuntimeException("User can only edit their own messages");
        }
        
        // Check if message is not too old (e.g., within 24 hours)
        if (message.getSentAt().isBefore(LocalDateTime.now().minusHours(24))) {
            throw new RuntimeException("Message is too old to edit");
        }
        
        message.setContent(newContent);
        message.setEditedAt(LocalDateTime.now());
        message.setIsEdited(true);
        
        message = messageRepository.save(message);
        
        MessageDto editedMessageDto = convertToDto(message);
        
        // Notify participants about the edit
        messageFanoutService.fanoutMessage(editedMessageDto, message.getConversation());
        
        return editedMessageDto;
    }
    
    /**
     * Delete a message
     */
    public void deleteMessage(Long messageId, Long userId) {
        log.info("Deleting message {} by user {}", messageId, userId);
        
        Message message = messageRepository.findById(messageId)
                .orElseThrow(() -> new RuntimeException("Message not found"));
        
        // Check if user is the sender
        if (!message.getSender().getId().equals(userId)) {
            throw new RuntimeException("User can only delete their own messages");
        }
        
        messageRepository.delete(message);
        
        // Notify participants about the deletion
        MessageDto deletedMessageDto = convertToDto(message);
        deletedMessageDto.setContent("[Message deleted]");
        messageFanoutService.fanoutMessage(deletedMessageDto, message.getConversation());
    }
    
    /**
     * Get message statistics for a conversation
     */
    @Transactional(readOnly = true)
    public MessageStatistics getMessageStatistics(Long conversationId) {
        long totalMessages = messageRepository.countMessagesByConversation(conversationId);
        
        return new MessageStatistics(conversationId, totalMessages);
    }
    
    /**
     * Convert Message entity to DTO
     */
    private MessageDto convertToDto(Message message) {
        MessageDto dto = new MessageDto();
        dto.setId(message.getId());
        dto.setContent(message.getContent());
        dto.setType(message.getType());
        dto.setSenderId(message.getSender().getId());
        dto.setSenderUsername(message.getSender().getUsername());
        dto.setSenderDisplayName(message.getSender().getDisplayName());
        dto.setConversationId(message.getConversation().getId());
        dto.setStatus(message.getStatus());
        dto.setSentAt(message.getSentAt());
        dto.setDeliveredAt(message.getDeliveredAt());
        dto.setReadAt(message.getReadAt());
        dto.setEditedAt(message.getEditedAt());
        dto.setIsEdited(message.getIsEdited());
        dto.setReplyToMessageId(message.getReplyToMessageId());
        
        if (message.getReceiver() != null) {
            dto.setReceiverId(message.getReceiver().getId());
        }
        
        return dto;
    }
    
    /**
     * Message statistics inner class
     */
    public static class MessageStatistics {
        private Long conversationId;
        private long totalMessages;
        
        public MessageStatistics(Long conversationId, long totalMessages) {
            this.conversationId = conversationId;
            this.totalMessages = totalMessages;
        }
        
        // Getters
        public Long getConversationId() { return conversationId; }
        public long getTotalMessages() { return totalMessages; }
    }
}