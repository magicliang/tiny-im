package com.example.imservice.service;

import com.example.imservice.dto.MessageDto;
import com.example.imservice.entity.Conversation;
import com.example.imservice.entity.Message;
import com.example.imservice.entity.User;
import com.example.imservice.repository.ConversationRepository;
import com.example.imservice.repository.MessageRepository;
import com.example.imservice.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MessageServiceTest {
    
    @Mock
    private MessageRepository messageRepository;
    
    @Mock
    private UserRepository userRepository;
    
    @Mock
    private ConversationRepository conversationRepository;
    
    @Mock
    private MessageFanoutService messageFanoutService;
    
    @InjectMocks
    private MessageService messageService;
    
    private User sender;
    private User receiver;
    private Conversation conversation;
    private MessageDto messageDto;
    private Message message;
    
    @BeforeEach
    void setUp() {
        // Set up test data
        sender = new User();
        sender.setId(1L);
        sender.setUsername("sender");
        sender.setDisplayName("Sender User");
        
        receiver = new User();
        receiver.setId(2L);
        receiver.setUsername("receiver");
        receiver.setDisplayName("Receiver User");
        
        conversation = new Conversation();
        conversation.setId(1L);
        conversation.setName("Test Conversation");
        conversation.setType(Conversation.ConversationType.DIRECT);
        
        Set<User> participants = new HashSet<>();
        participants.add(sender);
        participants.add(receiver);
        conversation.setParticipants(participants);
        
        messageDto = new MessageDto();
        messageDto.setContent("Test message");
        messageDto.setSenderId(1L);
        messageDto.setReceiverId(2L);
        messageDto.setConversationId(1L);
        messageDto.setType(Message.MessageType.TEXT);
        
        message = new Message();
        message.setId(1L);
        message.setContent("Test message");
        message.setSender(sender);
        message.setReceiver(receiver);
        message.setConversation(conversation);
        message.setType(Message.MessageType.TEXT);
        message.setStatus(Message.MessageStatus.SENT);
        message.setSentAt(LocalDateTime.now());
    }
    
    @Test
    void testSendMessage_Success() {
        // Given
        when(userRepository.findById(1L)).thenReturn(Optional.of(sender));
        when(conversationRepository.findById(1L)).thenReturn(Optional.of(conversation));
        when(userRepository.findById(2L)).thenReturn(Optional.of(receiver));
        when(messageRepository.save(any(Message.class))).thenReturn(message);
        when(conversationRepository.save(any(Conversation.class))).thenReturn(conversation);
        
        // When
        MessageDto result = messageService.sendMessage(messageDto);
        
        // Then
        assertNotNull(result);
        assertEquals("Test message", result.getContent());
        assertEquals(1L, result.getSenderId());
        assertEquals("sender", result.getSenderUsername());
        assertEquals("Sender User", result.getSenderDisplayName());
        assertEquals(2L, result.getReceiverId());
        assertEquals(1L, result.getConversationId());
        
        verify(messageRepository).save(any(Message.class));
        verify(conversationRepository).save(conversation);
        verify(messageFanoutService).fanoutMessage(any(MessageDto.class), eq(conversation));
    }
    
    @Test
    void testSendMessage_SenderNotFound_ThrowsException() {
        // Given
        when(userRepository.findById(1L)).thenReturn(Optional.empty());
        
        // When & Then
        RuntimeException exception = assertThrows(RuntimeException.class, 
                () -> messageService.sendMessage(messageDto));
        assertEquals("Sender not found", exception.getMessage());
        
        verify(messageRepository, never()).save(any());
        verify(messageFanoutService, never()).fanoutMessage(any(), any());
    }
    
    @Test
    void testSendMessage_ConversationNotFound_ThrowsException() {
        // Given
        when(userRepository.findById(1L)).thenReturn(Optional.of(sender));
        when(conversationRepository.findById(1L)).thenReturn(Optional.empty());
        
        // When & Then
        RuntimeException exception = assertThrows(RuntimeException.class, 
                () -> messageService.sendMessage(messageDto));
        assertEquals("Conversation not found", exception.getMessage());
        
        verify(messageRepository, never()).save(any());
        verify(messageFanoutService, never()).fanoutMessage(any(), any());
    }
    
    @Test
    void testSendMessage_SenderNotParticipant_ThrowsException() {
        // Given
        User nonParticipant = new User();
        nonParticipant.setId(3L);
        nonParticipant.setUsername("nonparticipant");
        
        when(userRepository.findById(1L)).thenReturn(Optional.of(nonParticipant));
        when(conversationRepository.findById(1L)).thenReturn(Optional.of(conversation));
        
        // When & Then
        RuntimeException exception = assertThrows(RuntimeException.class, 
                () -> messageService.sendMessage(messageDto));
        assertEquals("User is not a participant in this conversation", exception.getMessage());
        
        verify(messageRepository, never()).save(any());
        verify(messageFanoutService, never()).fanoutMessage(any(), any());
    }
    
    @Test
    void testGetConversationMessages_Success() {
        // Given
        Pageable pageable = PageRequest.of(0, 20);
        List<Message> messages = Arrays.asList(message);
        Page<Message> messagePage = new PageImpl<>(messages, pageable, 1);
        
        when(messageRepository.findByConversationIdOrderBySentAtDesc(1L, pageable))
                .thenReturn(messagePage);
        
        // When
        Page<MessageDto> result = messageService.getConversationMessages(1L, pageable);
        
        // Then
        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
        assertEquals("Test message", result.getContent().iterator().next().getContent());
        
        verify(messageRepository).findByConversationIdOrderBySentAtDesc(1L, pageable);
    }
    
    @Test
    void testGetRecentMessages_Success() {
        // Given
        LocalDateTime since = LocalDateTime.now().minusHours(1);
        List<Message> messages = Arrays.asList(message);
        
        when(messageRepository.findRecentMessages(1L, since)).thenReturn(messages);
        
        // When
        List<MessageDto> result = messageService.getRecentMessages(1L, since);
        
        // Then
        assertNotNull(result);
        assertEquals(1, result.size());
        assertEquals("Test message", result.get(0).getContent());
        
        verify(messageRepository).findRecentMessages(1L, since);
    }
    
    @Test
    void testMarkMessageAsDelivered_Success() {
        // Given
        when(messageRepository.findById(1L)).thenReturn(Optional.of(message));
        when(messageRepository.save(any(Message.class))).thenReturn(message);
        
        // When
        messageService.markMessageAsDelivered(1L);
        
        // Then
        verify(messageRepository).findById(1L);
        verify(messageRepository).save(message);
        assertEquals(Message.MessageStatus.DELIVERED, message.getStatus());
        assertNotNull(message.getDeliveredAt());
    }
    
    @Test
    void testMarkMessageAsRead_Success() {
        // Given
        when(messageRepository.findById(1L)).thenReturn(Optional.of(message));
        when(messageRepository.save(any(Message.class))).thenReturn(message);
        
        // When
        messageService.markMessageAsRead(1L);
        
        // Then
        verify(messageRepository).findById(1L);
        verify(messageRepository).save(message);
        assertEquals(Message.MessageStatus.READ, message.getStatus());
        assertNotNull(message.getReadAt());
        assertNotNull(message.getDeliveredAt());
    }
    
    @Test
    void testMarkConversationAsRead_Success() {
        // Given
        List<Message> unreadMessages = Arrays.asList(message);
        when(messageRepository.findUnreadMessages(1L)).thenReturn(unreadMessages);
        when(messageRepository.save(any(Message.class))).thenReturn(message);
        
        // When
        messageService.markConversationAsRead(1L, 1L);
        
        // Then
        verify(messageRepository).findUnreadMessages(1L);
        verify(messageRepository).save(message);
        assertEquals(Message.MessageStatus.READ, message.getStatus());
    }
    
    @Test
    void testGetUnreadMessageCount_Success() {
        // Given
        when(messageRepository.countUnreadMessages(1L)).thenReturn(5L);
        
        // When
        long count = messageService.getUnreadMessageCount(1L);
        
        // Then
        assertEquals(5L, count);
        verify(messageRepository).countUnreadMessages(1L);
    }
    
    @Test
    void testGetUnreadMessages_Success() {
        // Given
        List<Message> unreadMessages = Arrays.asList(message);
        when(messageRepository.findUnreadMessages(1L)).thenReturn(unreadMessages);
        
        // When
        List<MessageDto> result = messageService.getUnreadMessages(1L);
        
        // Then
        assertNotNull(result);
        assertEquals(1, result.size());
        assertEquals("Test message", result.get(0).getContent());
        
        verify(messageRepository).findUnreadMessages(1L);
    }
    
    @Test
    void testSearchMessages_Success() {
        // Given
        List<Message> searchResults = Arrays.asList(message);
        when(messageRepository.searchMessagesInConversation(1L, "test")).thenReturn(searchResults);
        
        // When
        List<MessageDto> result = messageService.searchMessages(1L, "test");
        
        // Then
        assertNotNull(result);
        assertEquals(1, result.size());
        assertEquals("Test message", result.get(0).getContent());
        
        verify(messageRepository).searchMessagesInConversation(1L, "test");
    }
    
    @Test
    void testEditMessage_Success() {
        // Given
        when(messageRepository.findById(1L)).thenReturn(Optional.of(message));
        when(messageRepository.save(any(Message.class))).thenReturn(message);
        
        // When
        MessageDto result = messageService.editMessage(1L, "Edited message", 1L);
        
        // Then
        assertNotNull(result);
        assertEquals("Edited message", result.getContent());
        assertTrue(result.getIsEdited());
        assertNotNull(result.getEditedAt());
        
        verify(messageRepository).findById(1L);
        verify(messageRepository).save(message);
        verify(messageFanoutService).fanoutMessage(any(MessageDto.class), eq(conversation));
    }
    
    @Test
    void testEditMessage_NotSender_ThrowsException() {
        // Given
        when(messageRepository.findById(1L)).thenReturn(Optional.of(message));
        
        // When & Then
        RuntimeException exception = assertThrows(RuntimeException.class, 
                () -> messageService.editMessage(1L, "Edited message", 2L));
        assertEquals("User can only edit their own messages", exception.getMessage());
        
        verify(messageRepository, never()).save(any());
        verify(messageFanoutService, never()).fanoutMessage(any(), any());
    }
    
    @Test
    void testEditMessage_TooOld_ThrowsException() {
        // Given
        message.setSentAt(LocalDateTime.now().minusDays(2)); // 2 days old
        when(messageRepository.findById(1L)).thenReturn(Optional.of(message));
        
        // When & Then
        RuntimeException exception = assertThrows(RuntimeException.class, 
                () -> messageService.editMessage(1L, "Edited message", 1L));
        assertEquals("Message is too old to edit", exception.getMessage());
        
        verify(messageRepository, never()).save(any());
        verify(messageFanoutService, never()).fanoutMessage(any(), any());
    }
    
    @Test
    void testDeleteMessage_Success() {
        // Given
        when(messageRepository.findById(1L)).thenReturn(Optional.of(message));
        
        // When
        messageService.deleteMessage(1L, 1L);
        
        // Then
        verify(messageRepository).findById(1L);
        verify(messageRepository).delete(message);
        verify(messageFanoutService).fanoutMessage(any(MessageDto.class), eq(conversation));
    }
    
    @Test
    void testDeleteMessage_NotSender_ThrowsException() {
        // Given
        when(messageRepository.findById(1L)).thenReturn(Optional.of(message));
        
        // When & Then
        RuntimeException exception = assertThrows(RuntimeException.class, 
                () -> messageService.deleteMessage(1L, 2L));
        assertEquals("User can only delete their own messages", exception.getMessage());
        
        verify(messageRepository, never()).delete(any());
        verify(messageFanoutService, never()).fanoutMessage(any(), any());
    }
    
    @Test
    void testGetMessageStatistics_Success() {
        // Given
        when(messageRepository.countMessagesByConversation(1L)).thenReturn(10L);
        
        // When
        MessageService.MessageStatistics result = messageService.getMessageStatistics(1L);
        
        // Then
        assertNotNull(result);
        assertEquals(1L, result.getConversationId());
        assertEquals(10L, result.getTotalMessages());
        
        verify(messageRepository).countMessagesByConversation(1L);
    }
}