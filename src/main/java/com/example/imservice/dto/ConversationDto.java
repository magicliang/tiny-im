package com.example.imservice.dto;

import com.example.imservice.entity.Conversation;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ConversationDto {
    
    private Long id;
    
    @NotBlank
    @Size(max = 100)
    private String name;
    
    private Conversation.ConversationType type;
    
    private Long createdBy;
    
    private LocalDateTime createdAt;
    
    private LocalDateTime lastMessageAt;
    
    private List<UserDto> participants;
    
    private MessageDto lastMessage;
    
    private int participantCount;
    
    private long unreadCount;
    
    // Constructor for creating new conversation
    public ConversationDto(String name, Conversation.ConversationType type, Long createdBy) {
        this.name = name;
        this.type = type;
        this.createdBy = createdBy;
    }
    
    // Create Group Conversation DTO
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateGroupRequest {
        @NotBlank
        @Size(max = 100)
        private String name;
        
        @NotNull
        private Set<Long> participantIds;
    }
    
    // Add Participants DTO
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AddParticipantsRequest {
        @NotNull
        private Set<Long> participantIds;
    }
}