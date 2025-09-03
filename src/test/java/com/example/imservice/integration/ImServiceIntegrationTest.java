package com.example.imservice.integration;

import com.example.imservice.dto.ConversationDto;
import com.example.imservice.dto.MessageDto;
import com.example.imservice.entity.Conversation;
import com.example.imservice.entity.Message;
import com.example.imservice.entity.User;
import com.example.imservice.repository.ConversationRepository;
import com.example.imservice.repository.MessageRepository;
import com.example.imservice.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureWebMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.util.HashSet;
import java.util.Set;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureWebMvc
@ActiveProfiles("test")
@Transactional
class ImServiceIntegrationTest {
    
    @Autowired
    private WebApplicationContext webApplicationContext;
    
    @Autowired
    private UserRepository userRepository;
    
    @Autowired
    private ConversationRepository conversationRepository;
    
    @Autowired
    private MessageRepository messageRepository;
    
    @Autowired
    private ObjectMapper objectMapper;
    
    private MockMvc mockMvc;
    private User user1;
    private User user2;
    private User user3;
    private Conversation directConversation;
    private Conversation groupConversation;
    
    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
        
        // Create test users
        user1 = new User();
        user1.setUsername("user1");
        user1.setEmail("user1@example.com");
        user1.setPassword("password123");
        user1.setDisplayName("User One");
        user1.setStatus(User.UserStatus.ONLINE);
        user1 = userRepository.save(user1);
        
        user2 = new User();
        user2.setUsername("user2");
        user2.setEmail("user2@example.com");
        user2.setPassword("password123");
        user2.setDisplayName("User Two");
        user2.setStatus(User.UserStatus.ONLINE);
        user2 = userRepository.save(user2);
        
        user3 = new User();
        user3.setUsername("user3");
        user3.setEmail("user3@example.com");
        user3.setPassword("password123");
        user3.setDisplayName("User Three");
        user3.setStatus(User.UserStatus.OFFLINE);
        user3 = userRepository.save(user3);
        
        // Create direct conversation
        directConversation = new Conversation();
        directConversation.setName("Direct Chat");
        directConversation.setType(Conversation.ConversationType.DIRECT);
        directConversation.setCreatedBy(user1.getId());
        
        Set<User> directParticipants = new HashSet<>();
        directParticipants.add(user1);
        directParticipants.add(user2);
        directConversation.setParticipants(directParticipants);
        directConversation = conversationRepository.save(directConversation);
        
        // Create group conversation
        groupConversation = new Conversation();
        groupConversation.setName("Group Chat");
        groupConversation.setType(Conversation.ConversationType.GROUP);
        groupConversation.setCreatedBy(user1.getId());
        
        Set<User> groupParticipants = new HashSet<>();
        groupParticipants.add(user1);
        groupParticipants.add(user2);
        groupParticipants.add(user3);
        groupConversation.setParticipants(groupParticipants);
        groupConversation = conversationRepository.save(groupConversation);
    }
    
    @Test
    void testCompleteMessageFlow() throws Exception {
        // 1. Send a message to direct conversation
        MessageDto messageDto = new MessageDto();
        messageDto.setContent("Hello from integration test!");
        messageDto.setSenderId(user1.getId());
        messageDto.setReceiverId(user2.getId());
        messageDto.setConversationId(directConversation.getId());
        messageDto.setType(Message.MessageType.TEXT);
        
        mockMvc.perform(post("/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(messageDto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value("Hello from integration test!"))
                .andExpect(jsonPath("$.senderId").value(user1.getId()))
                .andExpect(jsonPath("$.receiverId").value(user2.getId()))
                .andExpect(jsonPath("$.conversationId").value(directConversation.getId()));
        
        // 2. Verify message was saved in database
        assertEquals(1, messageRepository.count());
        Message savedMessage = messageRepository.findAll().get(0);
        assertEquals("Hello from integration test!", savedMessage.getContent());
        assertEquals(user1.getId(), savedMessage.getSender().getId());
        assertEquals(user2.getId(), savedMessage.getReceiver().getId());
        
        // 3. Get conversation messages
        mockMvc.perform(get("/messages/conversation/" + directConversation.getId())
                .param("page", "0")
                .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].content").value("Hello from integration test!"));
        
        // 4. Mark message as read
        mockMvc.perform(put("/messages/" + savedMessage.getId() + "/read"))
                .andExpect(status().isOk());
        
        // 5. Verify message status updated
        Message updatedMessage = messageRepository.findById(savedMessage.getId()).orElse(null);
        assertNotNull(updatedMessage);
        assertEquals(Message.MessageStatus.READ, updatedMessage.getStatus());
        assertNotNull(updatedMessage.getReadAt());
    }
    
    @Test
    void testGroupMessageFlow() throws Exception {
        // 1. Send a message to group conversation
        MessageDto groupMessageDto = new MessageDto();
        groupMessageDto.setContent("Hello group!");
        groupMessageDto.setSenderId(user1.getId());
        groupMessageDto.setConversationId(groupConversation.getId());
        groupMessageDto.setType(Message.MessageType.TEXT);
        
        mockMvc.perform(post("/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(groupMessageDto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value("Hello group!"))
                .andExpect(jsonPath("$.senderId").value(user1.getId()))
                .andExpect(jsonPath("$.conversationId").value(groupConversation.getId()));
        
        // 2. Verify message was saved
        assertEquals(1, messageRepository.count());
        Message savedMessage = messageRepository.findAll().get(0);
        assertEquals("Hello group!", savedMessage.getContent());
        assertEquals(groupConversation.getId(), savedMessage.getConversation().getId());
        
        // 3. Send another message from different user
        MessageDto secondMessageDto = new MessageDto();
        secondMessageDto.setContent("Reply from user2");
        secondMessageDto.setSenderId(user2.getId());
        secondMessageDto.setConversationId(groupConversation.getId());
        secondMessageDto.setType(Message.MessageType.TEXT);
        
        mockMvc.perform(post("/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(secondMessageDto)))
                .andExpect(status().isOk());
        
        // 4. Verify both messages exist
        assertEquals(2, messageRepository.count());
        
        // 5. Get conversation messages (should be ordered by sent time desc)
        mockMvc.perform(get("/messages/conversation/" + groupConversation.getId())
                .param("page", "0")
                .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].content").value("Reply from user2")) // Most recent first
                .andExpect(jsonPath("$.content[1].content").value("Hello group!"));
    }
    
    @Test
    void testConversationManagement() throws Exception {
        // 1. Create a new group conversation
        ConversationDto.CreateGroupRequest createRequest = new ConversationDto.CreateGroupRequest();
        createRequest.setName("New Test Group");
        Set<Long> participantIds = new HashSet<>();
        participantIds.add(user2.getId());
        participantIds.add(user3.getId());
        createRequest.setParticipantIds(participantIds);
        
        mockMvc.perform(post("/conversations/group")
                .param("creatorId", user1.getId().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("New Test Group"))
                .andExpect(jsonPath("$.type").value("GROUP"))
                .andExpect(jsonPath("$.createdBy").value(user1.getId()))
                .andExpect(jsonPath("$.participantCount").value(3)); // Creator + 2 participants
        
        // 2. Get user conversations
        mockMvc.perform(get("/conversations/user/" + user1.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3))) // Original direct + group + new group
                .andExpect(jsonPath("$[*].name", hasItems("Direct Chat", "Group Chat", "New Test Group")));
        
        // 3. Update conversation name
        Long newConversationId = conversationRepository.findGroupConversationsByName("New Test Group").get(0).getId();
        
        mockMvc.perform(put("/conversations/" + newConversationId + "/name")
                .param("name", "Updated Group Name")
                .param("requesterId", user1.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Updated Group Name"));
        
        // 4. Add participant to group
        ConversationDto.AddParticipantsRequest addRequest = new ConversationDto.AddParticipantsRequest();
        Set<Long> newParticipants = new HashSet<>();
        // Note: In a real scenario, we'd create another user, but for simplicity we'll test the endpoint
        addRequest.setParticipantIds(newParticipants);
        
        mockMvc.perform(post("/conversations/" + newConversationId + "/participants")
                .param("requesterId", user1.getId().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(addRequest)))
                .andExpect(status().isOk());
    }
    
    @Test
    void testMessageSearch() throws Exception {
        // 1. Create multiple messages with different content
        String[] messageContents = {
            "Hello world",
            "This is a test message",
            "Another message with different content",
            "Hello again, world!"
        };
        
        for (String content : messageContents) {
            MessageDto messageDto = new MessageDto();
            messageDto.setContent(content);
            messageDto.setSenderId(user1.getId());
            messageDto.setConversationId(directConversation.getId());
            messageDto.setType(Message.MessageType.TEXT);
            
            mockMvc.perform(post("/messages")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(messageDto)))
                    .andExpect(status().isOk());
        }
        
        // 2. Search for messages containing "Hello"
        mockMvc.perform(get("/messages/conversation/" + directConversation.getId() + "/search")
                .param("query", "Hello"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].content", hasItems("Hello world", "Hello again, world!")));
        
        // 3. Search for messages containing "test"
        mockMvc.perform(get("/messages/conversation/" + directConversation.getId() + "/search")
                .param("query", "test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].content").value("This is a test message"));
    }
    
    @Test
    void testMessageEditAndDelete() throws Exception {
        // 1. Send a message
        MessageDto messageDto = new MessageDto();
        messageDto.setContent("Original message");
        messageDto.setSenderId(user1.getId());
        messageDto.setConversationId(directConversation.getId());
        messageDto.setType(Message.MessageType.TEXT);
        
        mockMvc.perform(post("/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(messageDto)))
                .andExpect(status().isOk());
        
        Message savedMessage = messageRepository.findAll().get(0);
        
        // 2. Edit the message
        mockMvc.perform(put("/messages/" + savedMessage.getId())
                .param("content", "Edited message")
                .param("userId", user1.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value("Edited message"))
                .andExpect(jsonPath("$.isEdited").value(true));
        
        // 3. Verify edit in database
        Message editedMessage = messageRepository.findById(savedMessage.getId()).orElse(null);
        assertNotNull(editedMessage);
        assertEquals("Edited message", editedMessage.getContent());
        assertTrue(editedMessage.getIsEdited());
        assertNotNull(editedMessage.getEditedAt());
        
        // 4. Try to edit as different user (should fail)
        mockMvc.perform(put("/messages/" + savedMessage.getId())
                .param("content", "Unauthorized edit")
                .param("userId", user2.getId().toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("User can only edit their own messages"));
        
        // 5. Delete the message
        mockMvc.perform(delete("/messages/" + savedMessage.getId())
                .param("userId", user1.getId().toString()))
                .andExpect(status().isOk());
        
        // 6. Verify deletion
        assertEquals(0, messageRepository.count());
    }
    
    @Test
    void testUnreadMessageTracking() throws Exception {
        // 1. Send messages from user1 to user2
        for (int i = 1; i <= 3; i++) {
            MessageDto messageDto = new MessageDto();
            messageDto.setContent("Message " + i);
            messageDto.setSenderId(user1.getId());
            messageDto.setReceiverId(user2.getId());
            messageDto.setConversationId(directConversation.getId());
            messageDto.setType(Message.MessageType.TEXT);
            
            mockMvc.perform(post("/messages")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(messageDto)))
                    .andExpect(status().isOk());
        }
        
        // 2. Check unread count for user2
        mockMvc.perform(get("/messages/unread/count")
                .param("userId", user2.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(content().string("3"));
        
        // 3. Get unread messages for user2
        mockMvc.perform(get("/messages/unread")
                .param("userId", user2.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)));
        
        // 4. Mark conversation as read for user2
        mockMvc.perform(put("/messages/conversation/" + directConversation.getId() + "/read")
                .param("userId", user2.getId().toString()))
                .andExpect(status().isOk());
        
        // 5. Check unread count again (should be 0)
        mockMvc.perform(get("/messages/unread/count")
                .param("userId", user2.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(content().string("0"));
    }
    
    @Test
    void testMessageStatistics() throws Exception {
        // 1. Send multiple messages to the conversation
        for (int i = 1; i <= 5; i++) {
            MessageDto messageDto = new MessageDto();
            messageDto.setContent("Message " + i);
            messageDto.setSenderId(user1.getId());
            messageDto.setConversationId(directConversation.getId());
            messageDto.setType(Message.MessageType.TEXT);
            
            mockMvc.perform(post("/messages")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(messageDto)))
                    .andExpect(status().isOk());
        }
        
        // 2. Get message statistics
        mockMvc.perform(get("/messages/conversation/" + directConversation.getId() + "/statistics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversationId").value(directConversation.getId()))
                .andExpect(jsonPath("$.totalMessages").value(5));
        
        // 3. Get conversation statistics
        mockMvc.perform(get("/conversations/" + directConversation.getId() + "/statistics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversationId").value(directConversation.getId()))
                .andExpect(jsonPath("$.participantCount").value(2))
                .andExpect(jsonPath("$.messageCount").value(5));
    }
}