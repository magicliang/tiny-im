package com.example.imservice.dto;

import com.example.imservice.entity.Message;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class MessageDto {
    
    private Long id;
    
    @NotBlank
    @Size(max = 4000)
    private String content;
    
    private Message.MessageType type = Message.MessageType.TEXT;
    
    @NotNull
    private Long senderId;
    
    private String senderUsername;
    
    private String senderDisplayName;
    
    private Long receiverId;
    
    @NotNull
    private Long conversationId;
    
    private Message.MessageStatus status;
    
    private LocalDateTime sentAt;
    
    private LocalDateTime deliveredAt;
    
    private LocalDateTime readAt;
    
    private LocalDateTime editedAt;
    
    private Boolean isEdited = false;
    
    private Long replyToMessageId;
    
    // Constructor for creating new message
    public MessageDto(String content, Long senderId, Long conversationId) {
        this.content = content;
        this.senderId = senderId;
        this.conversationId = conversationId;
        this.type = Message.MessageType.TEXT;
        this.status = Message.MessageStatus.SENT;
        this.isEdited = false;
    }
    
    // Constructor for direct message
    public MessageDto(String content, Long senderId, Long receiverId, Long conversationId) {
        this(content, senderId, conversationId);
        this.receiverId = receiverId;
    }
}