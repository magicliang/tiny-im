package com.example.imservice.controller;

import com.example.imservice.dto.MessageDto;
import com.example.imservice.entity.Message;
import com.example.imservice.service.MessageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(MessageController.class)
class MessageControllerTest {
    
    @Autowired
    private MockMvc mockMvc;
    
    @MockBean
    private MessageService messageService;
    
    @Autowired
    private ObjectMapper objectMapper;
    
    private MessageDto messageDto;
    
    @BeforeEach
    void setUp() {
        messageDto = new MessageDto();
        messageDto.setId(1L);
        messageDto.setContent("Test message");
        messageDto.setSenderId(1L);
        messageDto.setSenderUsername("sender");
        messageDto.setSenderDisplayName("Sender User");
        messageDto.setConversationId(1L);
        messageDto.setType(Message.MessageType.TEXT);
        messageDto.setStatus(Message.MessageStatus.SENT);
        messageDto.setSentAt(LocalDateTime.now());
    }
    
    @Test
    void testSendMessage_Success() throws Exception {
        // Given
        MessageDto requestDto = new MessageDto();
        requestDto.setContent("Test message");
        requestDto.setSenderId(1L);
        requestDto.setConversationId(1L);
        
        when(messageService.sendMessage(any(MessageDto.class))).thenReturn(messageDto);
        
        // When & Then
        mockMvc.perform(post("/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1L))
                .andExpect(jsonPath("$.content").value("Test message"))
                .andExpect(jsonPath("$.senderId").value(1L))
                .andExpect(jsonPath("$.senderUsername").value("sender"))
                .andExpect(jsonPath("$.conversationId").value(1L));
        
        verify(messageService).sendMessage(any(MessageDto.class));
    }
    
    @Test
    void testSendMessage_InvalidInput_ReturnsBadRequest() throws Exception {
        // Given - Empty content
        MessageDto invalidDto = new MessageDto();
        invalidDto.setSenderId(1L);
        invalidDto.setConversationId(1L);
        // content is null/empty
        
        // When & Then
        mockMvc.perform(post("/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(invalidDto)))
                .andExpect(status().isBadRequest());
        
        verify(messageService, never()).sendMessage(any());
    }
    
    @Test
    void testGetConversationMessages_Success() throws Exception {
        // Given
        List<MessageDto> messages = Arrays.asList(messageDto);
        Page<MessageDto> messagePage = new PageImpl<>(messages, PageRequest.of(0, 20), 1);
        
        when(messageService.getConversationMessages(eq(1L), any())).thenReturn(messagePage);
        
        // When & Then
        mockMvc.perform(get("/messages/conversation/1")
                .param("page", "0")
                .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.content[0].id").value(1L))
                .andExpect(jsonPath("$.content[0].content").value("Test message"))
                .andExpect(jsonPath("$.totalElements").value(1));
        
        verify(messageService).getConversationMessages(eq(1L), any());
    }
    
    @Test
    void testGetRecentMessages_Success() throws Exception {
        // Given
        List<MessageDto> messages = Arrays.asList(messageDto);
        when(messageService.getRecentMessages(eq(1L), any(LocalDateTime.class))).thenReturn(messages);
        
        // When & Then
        mockMvc.perform(get("/messages/conversation/1/recent")
                .param("since", "2023-01-01T00:00:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].id").value(1L))
                .andExpect(jsonPath("$[0].content").value("Test message"));
        
        verify(messageService).getRecentMessages(eq(1L), any(LocalDateTime.class));
    }
    
    @Test
    void testMarkMessageAsDelivered_Success() throws Exception {
        // Given
        doNothing().when(messageService).markMessageAsDelivered(1L);
        
        // When & Then
        mockMvc.perform(put("/messages/1/delivered"))
                .andExpect(status().isOk());
        
        verify(messageService).markMessageAsDelivered(1L);
    }
    
    @Test
    void testMarkMessageAsRead_Success() throws Exception {
        // Given
        doNothing().when(messageService).markMessageAsRead(1L);
        
        // When & Then
        mockMvc.perform(put("/messages/1/read"))
                .andExpect(status().isOk());
        
        verify(messageService).markMessageAsRead(1L);
    }
    
    @Test
    void testMarkConversationAsRead_Success() throws Exception {
        // Given
        doNothing().when(messageService).markConversationAsRead(1L, 1L);
        
        // When & Then
        mockMvc.perform(put("/messages/conversation/1/read")
                .param("userId", "1"))
                .andExpect(status().isOk());
        
        verify(messageService).markConversationAsRead(1L, 1L);
    }
    
    @Test
    void testGetUnreadMessageCount_Success() throws Exception {
        // Given
        when(messageService.getUnreadMessageCount(1L)).thenReturn(5L);
        
        // When & Then
        mockMvc.perform(get("/messages/unread/count")
                .param("userId", "1"))
                .andExpect(status().isOk())
                .andExpect(content().string("5"));
        
        verify(messageService).getUnreadMessageCount(1L);
    }
    
    @Test
    void testGetUnreadMessages_Success() throws Exception {
        // Given
        List<MessageDto> unreadMessages = Arrays.asList(messageDto);
        when(messageService.getUnreadMessages(1L)).thenReturn(unreadMessages);
        
        // When & Then
        mockMvc.perform(get("/messages/unread")
                .param("userId", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].id").value(1L))
                .andExpect(jsonPath("$[0].content").value("Test message"));
        
        verify(messageService).getUnreadMessages(1L);
    }
    
    @Test
    void testSearchMessages_Success() throws Exception {
        // Given
        List<MessageDto> searchResults = Arrays.asList(messageDto);
        when(messageService.searchMessages(1L, "test")).thenReturn(searchResults);
        
        // When & Then
        mockMvc.perform(get("/messages/conversation/1/search")
                .param("query", "test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].id").value(1L))
                .andExpect(jsonPath("$[0].content").value("Test message"));
        
        verify(messageService).searchMessages(1L, "test");
    }
    
    @Test
    void testEditMessage_Success() throws Exception {
        // Given
        MessageDto editedMessage = new MessageDto();
        editedMessage.setId(1L);
        editedMessage.setContent("Edited message");
        editedMessage.setIsEdited(true);
        editedMessage.setEditedAt(LocalDateTime.now());
        
        when(messageService.editMessage(1L, "Edited message", 1L)).thenReturn(editedMessage);
        
        // When & Then
        mockMvc.perform(put("/messages/1")
                .param("content", "Edited message")
                .param("userId", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1L))
                .andExpect(jsonPath("$.content").value("Edited message"))
                .andExpect(jsonPath("$.isEdited").value(true));
        
        verify(messageService).editMessage(1L, "Edited message", 1L);
    }
    
    @Test
    void testDeleteMessage_Success() throws Exception {
        // Given
        doNothing().when(messageService).deleteMessage(1L, 1L);
        
        // When & Then
        mockMvc.perform(delete("/messages/1")
                .param("userId", "1"))
                .andExpect(status().isOk());
        
        verify(messageService).deleteMessage(1L, 1L);
    }
    
    @Test
    void testGetMessageStatistics_Success() throws Exception {
        // Given
        MessageService.MessageStatistics statistics = 
                new MessageService.MessageStatistics(1L, 10L);
        when(messageService.getMessageStatistics(1L)).thenReturn(statistics);
        
        // When & Then
        mockMvc.perform(get("/messages/conversation/1/statistics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversationId").value(1L))
                .andExpect(jsonPath("$.totalMessages").value(10L));
        
        verify(messageService).getMessageStatistics(1L);
    }
    
    @Test
    void testSendMessage_ServiceException_ReturnsBadRequest() throws Exception {
        // Given
        MessageDto requestDto = new MessageDto();
        requestDto.setContent("Test message");
        requestDto.setSenderId(1L);
        requestDto.setConversationId(1L);
        
        when(messageService.sendMessage(any(MessageDto.class)))
                .thenThrow(new RuntimeException("Sender not found"));
        
        // When & Then
        mockMvc.perform(post("/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Sender not found"));
        
        verify(messageService).sendMessage(any(MessageDto.class));
    }
    
    @Test
    void testEditMessage_ServiceException_ReturnsBadRequest() throws Exception {
        // Given
        when(messageService.editMessage(1L, "Edited message", 2L))
                .thenThrow(new RuntimeException("User can only edit their own messages"));
        
        // When & Then
        mockMvc.perform(put("/messages/1")
                .param("content", "Edited message")
                .param("userId", "2"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("User can only edit their own messages"));
        
        verify(messageService).editMessage(1L, "Edited message", 2L);
    }
    
    @Test
    void testDeleteMessage_ServiceException_ReturnsBadRequest() throws Exception {
        // Given
        doThrow(new RuntimeException("User can only delete their own messages"))
                .when(messageService).deleteMessage(1L, 2L);
        
        // When & Then
        mockMvc.perform(delete("/messages/1")
                .param("userId", "2"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("User can only delete their own messages"));
        
        verify(messageService).deleteMessage(1L, 2L);
    }
}