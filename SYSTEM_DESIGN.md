# IM Service System Design

## Table of Contents
1. [System Requirements](#system-requirements)
2. [Capacity Estimation](#capacity-estimation)
3. [System APIs](#system-apis)
4. [High-Level Design](#high-level-design)
5. [Detailed Design](#detailed-design)
6. [Database Design](#database-design)
7. [Scalability](#scalability)
8. [High Fan-out Handling](#high-fan-out-handling)
9. [Reliability and Fault Tolerance](#reliability-and-fault-tolerance)
10. [Security](#security)
11. [Monitoring and Observability](#monitoring-and-observability)
12. [Deployment Architecture](#deployment-architecture)

## System Requirements

### Functional Requirements
1. **User Management**
   - User registration and authentication
   - User profile management
   - Online/offline status tracking

2. **Messaging**
   - Send and receive text messages
   - Support for different message types (text, image, file, etc.)
   - Message delivery confirmation
   - Message read receipts
   - Message editing and deletion

3. **Conversations**
   - Direct messaging between two users
   - Group messaging with multiple participants
   - Conversation management (create, update, delete)
   - Add/remove participants from groups

4. **Real-time Features**
   - Real-time message delivery
   - Typing indicators
   - Presence updates
   - Push notifications for offline users

### Non-Functional Requirements
1. **Scalability**
   - Support millions of users
   - Handle high fan-out scenarios (large groups)
   - Horizontal scaling capability

2. **Performance**
   - Low latency message delivery (<100ms)
   - High throughput (100K+ messages/second)
   - Efficient handling of concurrent connections

3. **Reliability**
   - 99.9% uptime
   - Message delivery guarantee
   - Data consistency and durability

4. **Security**
   - End-to-end encryption (future enhancement)
   - Authentication and authorization
   - Rate limiting and abuse prevention

## Capacity Estimation

### Assumptions
- **Daily Active Users (DAU)**: 10 million
- **Messages per user per day**: 50
- **Average message size**: 100 bytes
- **Peak traffic**: 3x average
- **Group conversations**: 20% of all conversations
- **Average group size**: 10 users
- **Large groups (>100 users)**: 1% of all groups

### Traffic Estimates
- **Messages per day**: 10M × 50 = 500M messages/day
- **Messages per second**: 500M / (24 × 3600) ≈ 5,800 messages/second
- **Peak messages per second**: 5,800 × 3 ≈ 17,400 messages/second

### Storage Estimates
- **Message storage per day**: 500M × 100 bytes = 50GB/day
- **Message storage per year**: 50GB × 365 ≈ 18TB/year
- **Metadata overhead**: 30% additional storage
- **Total storage per year**: 18TB × 1.3 ≈ 23TB/year

### Bandwidth Estimates
- **Incoming data**: 17,400 × 100 bytes ≈ 1.7MB/second
- **Outgoing data** (considering fan-out): 1.7MB × 10 (average fan-out) ≈ 17MB/second

## System APIs

### User Management APIs
```
POST /api/users/register
POST /api/users/login
GET /api/users/profile/{userId}
PUT /api/users/profile/{userId}
PUT /api/users/status
```

### Conversation APIs
```
POST /api/conversations/direct
POST /api/conversations/group
GET /api/conversations/user/{userId}
GET /api/conversations/{conversationId}
PUT /api/conversations/{conversationId}/name
POST /api/conversations/{conversationId}/participants
DELETE /api/conversations/{conversationId}/participants/{userId}
```

### Message APIs
```
POST /api/messages
GET /api/messages/conversation/{conversationId}
PUT /api/messages/{messageId}/read
PUT /api/messages/{messageId}/delivered
GET /api/messages/unread
PUT /api/messages/{messageId}
DELETE /api/messages/{messageId}
```

### WebSocket APIs
```
WS /ws?userId={userId}
- Message types: ping, typing, message_read, presence_update
```

## High-Level Design

```
┌─────────────────┐    ┌─────────────────┐    ┌─────────────────┐
│   Mobile App    │    │    Web Client   │    │   Desktop App   │
└─────────┬───────┘    └─────────┬───────┘    └─────────┬───────┘
          │                      │                      │
          └──────────────────────┼──────────────────────┘
                                 │
                    ┌─────────────┴─────────────┐
                    │     Load Balancer         │
                    └─────────────┬─────────────┘
                                  │
                    ┌─────────────┴─────────────┐
                    │     API Gateway           │
                    └─────────────┬─────────────┘
                                  │
          ┌───────────────────────┼───────────────────────┐
          │                       │                       │
┌─────────┴─────────┐   ┌─────────┴─────────┐   ┌─────────┴─────────┐
│   IM Service      │   │   IM Service      │   │   IM Service      │
│   Instance 1      │   │   Instance 2      │   │   Instance 3      │
└─────────┬─────────┘   └─────────┬─────────┘   └─────────┬─────────┘
          │                       │                       │
          └───────────────────────┼───────────────────────┘
                                  │
                    ┌─────────────┴─────────────┐
                    │     Message Queue         │
                    │     (Redis Pub/Sub)       │
                    └─────────────┬─────────────┘
                                  │
          ┌───────────────────────┼───────────────────────┐
          │                       │                       │
┌─────────┴─────────┐   ┌─────────┴─────────┐   ┌─────────┴─────────┐
│   Database        │   │   Redis Cache     │   │   File Storage    │
│   (H2/PostgreSQL) │   │                   │   │                   │
└───────────────────┘   └───────────────────┘   └───────────────────┘
```

## Detailed Design

### Core Components

#### 1. IM Service Application
- **Spring Boot** application with embedded Tomcat
- **WebSocket** support for real-time communication
- **REST APIs** for HTTP-based operations
- **Async processing** for non-blocking operations

#### 2. Message Fanout Service
- Handles message distribution to multiple recipients
- Implements different strategies based on group size:
  - **Direct fanout**: Small groups (<100 users)
  - **Batch fanout**: Medium groups (100-1000 users)
  - **Pub/Sub fanout**: Large groups (>1000 users)

#### 3. WebSocket Service
- Manages WebSocket connections
- Handles real-time message delivery
- Supports multiple sessions per user (multi-device)
- Implements connection pooling and cleanup

#### 4. Message Queue Service
- Handles offline message delivery
- Implements retry logic for failed deliveries
- Manages message persistence for offline users

### Message Flow

#### 1. Sending a Message
```
1. Client sends message via REST API
2. IM Service validates and saves message
3. Message Fanout Service determines delivery strategy
4. For online users: WebSocket Service delivers immediately
5. For offline users: Message Queue Service queues message
6. Delivery confirmations sent back to sender
```

#### 2. Real-time Delivery
```
1. WebSocket connection established with userId
2. User marked as online in Redis
3. Incoming messages delivered via WebSocket
4. Typing indicators and presence updates broadcasted
5. Connection cleanup on disconnect
```

## Database Design

### Database Design Challenges and Solutions

#### 1. High Fan-out Problem at Database Level
**Challenge**: When a message is sent to a large group (10,000+ users), we need to:
- Store the message once (avoid duplication)
- Track delivery status for each recipient
- Support efficient queries for unread messages
- Handle concurrent read/write operations

**Solution**: Hybrid approach with message deduplication
```sql
-- Single message storage
CREATE TABLE messages (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    content TEXT NOT NULL,
    conversation_id BIGINT NOT NULL,
    sender_id BIGINT NOT NULL,
    sent_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    -- Message stored once, not per recipient
    INDEX idx_conversation_time (conversation_id, sent_at)
);

-- Separate delivery tracking for fan-out
CREATE TABLE message_deliveries (
    message_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    status ENUM('SENT', 'DELIVERED', 'READ') DEFAULT 'SENT',
    delivered_at TIMESTAMP NULL,
    read_at TIMESTAMP NULL,
    PRIMARY KEY (message_id, user_id),
    INDEX idx_user_unread (user_id, status, delivered_at)
);
```

#### 2. Conversation Participant Management
**Challenge**: Large group conversations require efficient participant management:
- Quick lookup of conversation members
- Support for adding/removing participants
- Permission management (admin, member, etc.)

**Solution**: Optimized many-to-many relationship
```sql
CREATE TABLE conversation_participants (
    conversation_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    role ENUM('ADMIN', 'MEMBER') DEFAULT 'MEMBER',
    joined_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    left_at TIMESTAMP NULL,
    is_active BOOLEAN DEFAULT TRUE,
    PRIMARY KEY (conversation_id, user_id),
    INDEX idx_user_conversations (user_id, is_active),
    INDEX idx_conversation_members (conversation_id, is_active)
);
```

#### 3. Message Threading and Replies
**Challenge**: Support threaded conversations and message replies:
- Self-referencing foreign keys
- Efficient query for message threads
- Prevent circular references

**Solution**: Self-referencing with depth control
```sql
ALTER TABLE messages ADD COLUMN (
    reply_to_message_id BIGINT NULL,
    thread_root_id BIGINT NULL,
    thread_depth INT DEFAULT 0,
    FOREIGN KEY (reply_to_message_id) REFERENCES messages(id),
    FOREIGN KEY (thread_root_id) REFERENCES messages(id),
    INDEX idx_thread_root (thread_root_id, sent_at),
    CONSTRAINT chk_thread_depth CHECK (thread_depth <= 10)
);
```

#### 4. Indexing Strategy for Performance
**Challenge**: Support various query patterns efficiently:
- Recent messages in a conversation
- Unread messages for a user
- Search messages by content
- User's conversation list

**Solution**: Composite indexes for common queries
```sql
-- For conversation message history
CREATE INDEX idx_conv_messages ON messages (conversation_id, sent_at DESC);

-- For unread message counts
CREATE INDEX idx_user_unread ON message_deliveries (user_id, status, message_id);

-- For user's active conversations
CREATE INDEX idx_user_active_convs ON conversation_participants 
    (user_id, is_active, conversation_id);

-- For full-text search (MySQL)
CREATE FULLTEXT INDEX idx_message_content ON messages (content);
```

#### 5. Data Partitioning Strategy
**Challenge**: Handle massive message volumes (millions of messages):
- Query performance degradation
- Storage management
- Backup and maintenance

**Solution**: Time-based partitioning
```sql
-- Partition messages by month
CREATE TABLE messages (
    id BIGINT NOT NULL,
    content TEXT NOT NULL,
    conversation_id BIGINT NOT NULL,
    sender_id BIGINT NOT NULL,
    sent_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id, sent_at)
) PARTITION BY RANGE (YEAR(sent_at) * 100 + MONTH(sent_at)) (
    PARTITION p202401 VALUES LESS THAN (202402),
    PARTITION p202402 VALUES LESS THAN (202403),
    -- ... monthly partitions
    PARTITION p_future VALUES LESS THAN MAXVALUE
);
```

### Entity Relationship Diagram
```
┌─────────────────┐    ┌─────────────────┐    ┌─────────────────┐
│      Users      │    │  Conversations  │    │    Messages     │
├─────────────────┤    ├─────────────────┤    ├─────────────────┤
│ id (PK)         │    │ id (PK)         │    │ id (PK)         │
│ username        │    │ name            │    │ content         │
│ email           │    │ type            │    │ type            │
│ password        │    │ created_by      │    │ sender_id (FK)  │
│ display_name    │    │ created_at      │    │ receiver_id(FK) │
│ avatar_url      │    │ updated_at      │    │ conversation_id │
│ status          │    │ last_message_at │    │ status          │
│ last_seen       │    └─────────────────┘    │ sent_at         │
│ created_at      │                           │ delivered_at    │
│ updated_at      │                           │ read_at         │
└─────────────────┘                           │ edited_at       │
         │                                    │ is_edited       │
         │                                    │ reply_to_msg_id │
         │                                    │ thread_root_id  │
         │                                    │ thread_depth    │
         │                                    └─────────────────┘
         │                                             │
         │                                             │
         └─────────────────┐         ┌─────────────────┘
                           │         │
                    ┌─────────────────┐    ┌─────────────────┐
                    │ Conversation    │    │ Message         │
                    │ Participants    │    │ Deliveries      │
                    ├─────────────────┤    ├─────────────────┤
                    │ conversation_id │    │ message_id (FK) │
                    │ user_id         │    │ user_id (FK)    │
                    │ role            │    │ status          │
                    │ joined_at       │    │ delivered_at    │
                    │ left_at         │    │ read_at         │
                    │ is_active       │    └─────────────────┘
                    └─────────────────┘
```

### Database Schema

#### Users Table
```sql
CREATE TABLE users (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    username VARCHAR(50) UNIQUE NOT NULL,
    email VARCHAR(100) UNIQUE NOT NULL,
    password VARCHAR(100) NOT NULL,
    display_name VARCHAR(100),
    avatar_url VARCHAR(255),
    status VARCHAR(20) NOT NULL DEFAULT 'OFFLINE',
    last_seen TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);
```

#### Conversations Table
```sql
CREATE TABLE conversations (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    type VARCHAR(20) NOT NULL,
    created_by BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    last_message_at TIMESTAMP,
    FOREIGN KEY (created_by) REFERENCES users(id)
);
```

#### Messages Table
```sql
CREATE TABLE messages (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    content TEXT NOT NULL,
    type VARCHAR(20) NOT NULL DEFAULT 'TEXT',
    sender_id BIGINT NOT NULL,
    receiver_id BIGINT,
    conversation_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'SENT',
    sent_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    delivered_at TIMESTAMP,
    read_at TIMESTAMP,
    edited_at TIMESTAMP,
    is_edited BOOLEAN DEFAULT FALSE,
    reply_to_message_id BIGINT,
    FOREIGN KEY (sender_id) REFERENCES users(id),
    FOREIGN KEY (receiver_id) REFERENCES users(id),
    FOREIGN KEY (conversation_id) REFERENCES conversations(id),
    FOREIGN KEY (reply_to_message_id) REFERENCES messages(id)
);
```

## Scalability

### Horizontal Scaling Strategies

#### 1. Application Layer Scaling
- **Stateless services**: All IM service instances are stateless
- **Load balancing**: Round-robin distribution of requests
- **Auto-scaling**: Kubernetes HPA based on CPU/memory usage
- **Session affinity**: WebSocket connections use sticky sessions

#### 2. Database Scaling
- **Read replicas**: Separate read and write operations
- **Sharding**: Partition data by user_id or conversation_id
- **Connection pooling**: Efficient database connection management

#### 3. Cache Layer Scaling
- **Redis clustering**: Distributed caching across multiple nodes
- **Cache partitioning**: Separate caches for different data types
- **Cache warming**: Proactive loading of frequently accessed data

### Vertical Scaling Considerations
- **Memory optimization**: Efficient object management and GC tuning
- **CPU optimization**: Async processing and thread pool management
- **I/O optimization**: Non-blocking I/O operations

## High Fan-out Handling

### Problem Statement
Large group conversations can have thousands of participants, creating a "fan-out" problem where a single message needs to be delivered to many recipients simultaneously.

### Solution Architecture

#### 1. Tiered Fanout Strategy
```java
if (recipients.size() <= 100) {
    // Direct fanout - immediate delivery
    handleDirectFanout(message, recipients);
} else if (recipients.size() <= 1000) {
    // Batch fanout - process in batches
    handleBatchFanout(message, recipients);
} else {
    // Pub/Sub fanout - use Redis pub/sub
    handleHighFanout(message, recipients);
}
```

#### 2. Batch Processing
- **Batch size**: Configurable (default: 100 recipients per batch)
- **Parallel processing**: Multiple batches processed concurrently
- **Error handling**: Failed batches retried independently

#### 3. Redis Pub/Sub for Large Groups
- **Channel per conversation**: `message_channel_{conversationId}`
- **Subscriber management**: Users subscribe to relevant channels
- **Message persistence**: Offline users get queued messages

#### 4. Circuit Breaker Pattern
- **Failure detection**: Monitor delivery success rates
- **Fallback mechanism**: Queue messages when delivery fails
- **Recovery**: Gradual restoration of normal operation

### Performance Optimizations

#### 1. Connection Pooling
- **WebSocket pools**: Reuse connections efficiently
- **Database pools**: Optimize database connection usage
- **Redis pools**: Manage Redis connections

#### 2. Async Processing
- **CompletableFuture**: Non-blocking message delivery
- **Thread pools**: Dedicated pools for different operations
- **Event-driven**: Reactive programming patterns

#### 3. Caching Strategies
- **Online users cache**: Redis set for quick lookup
- **Conversation metadata**: Cache participant lists
- **Message templates**: Cache frequently used data

## Reliability and Fault Tolerance

### Message Delivery Guarantees

#### 1. At-Least-Once Delivery
- **Message persistence**: All messages saved to database
- **Retry mechanism**: Failed deliveries retried with exponential backoff
- **Dead letter queue**: Messages that fail after max retries

#### 2. Idempotency
- **Message deduplication**: Prevent duplicate message delivery
- **Unique message IDs**: UUID-based message identification
- **Client-side handling**: Clients handle duplicate messages gracefully

### Fault Tolerance Mechanisms

#### 1. Service Level
- **Health checks**: Kubernetes liveness and readiness probes
- **Graceful shutdown**: Proper connection cleanup on shutdown
- **Circuit breakers**: Prevent cascade failures

#### 2. Data Level
- **Database replication**: Master-slave setup for data redundancy
- **Backup strategies**: Regular database backups
- **Point-in-time recovery**: Ability to restore to specific timestamps

#### 3. Network Level
- **Connection retry**: Automatic reconnection for WebSocket clients
- **Timeout handling**: Proper timeout configuration
- **Load balancer health checks**: Remove unhealthy instances

## Security

### Authentication and Authorization
- **JWT tokens**: Stateless authentication
- **Role-based access**: User permissions and roles
- **Session management**: Secure session handling

### Data Protection
- **Input validation**: Sanitize all user inputs
- **SQL injection prevention**: Parameterized queries
- **XSS protection**: Output encoding and CSP headers

### Network Security
- **HTTPS/WSS**: Encrypted communication
- **CORS configuration**: Proper cross-origin settings
- **Rate limiting**: Prevent abuse and DoS attacks

### Future Enhancements
- **End-to-end encryption**: Message encryption at client level
- **Message signing**: Digital signatures for message integrity
- **Key management**: Secure key distribution and rotation

## Monitoring and Observability

### Metrics Collection
- **Application metrics**: Message throughput, response times
- **System metrics**: CPU, memory, disk usage
- **Business metrics**: Active users, message counts

### Logging Strategy
- **Structured logging**: JSON format for easy parsing
- **Log levels**: Appropriate logging levels for different environments
- **Centralized logging**: ELK stack or similar solution

### Health Monitoring
- **Health endpoints**: Spring Boot Actuator endpoints
- **Alerting**: Prometheus + Grafana for monitoring
- **Distributed tracing**: Request tracing across services

### Performance Monitoring
- **Response time tracking**: API and WebSocket performance
- **Error rate monitoring**: Track and alert on error rates
- **Capacity planning**: Monitor resource usage trends

## Deployment Architecture

### Kubernetes Deployment

#### 1. Namespace Organization
```yaml
apiVersion: v1
kind: Namespace
metadata:
  name: im-service
```

#### 2. Application Deployment
- **Replica count**: 3 instances for high availability
- **Resource limits**: CPU and memory constraints
- **Health checks**: Liveness and readiness probes
- **Rolling updates**: Zero-downtime deployments

#### 3. Service Configuration
- **LoadBalancer**: External access to the service
- **ClusterIP**: Internal service communication
- **Ingress**: HTTP/HTTPS routing and SSL termination

#### 4. Auto-scaling
- **HPA**: Horizontal Pod Autoscaler based on metrics
- **VPA**: Vertical Pod Autoscaler for resource optimization
- **Cluster autoscaling**: Node-level scaling

### Infrastructure Components

#### 1. Redis Deployment
- **Single instance**: For development/testing
- **Redis Cluster**: For production high availability
- **Persistent volumes**: Data persistence across restarts

#### 2. Database Setup
- **H2 in-memory**: For development and testing
- **PostgreSQL**: For production deployment
- **Connection pooling**: HikariCP configuration

#### 3. Load Balancing
- **Nginx Ingress**: HTTP load balancing
- **Service mesh**: Istio for advanced traffic management
- **Session affinity**: Sticky sessions for WebSocket connections

### CI/CD Pipeline

#### 1. Build Process
- **Maven build**: Compile and package application
- **Docker build**: Create container images
- **Security scanning**: Vulnerability assessment

#### 2. Testing Strategy
- **Unit tests**: Component-level testing
- **Integration tests**: End-to-end testing
- **Load testing**: Performance validation

#### 3. Deployment Strategy
- **Blue-green deployment**: Zero-downtime releases
- **Canary deployment**: Gradual rollout
- **Rollback capability**: Quick reversion on issues

## Conclusion

This IM service design provides a scalable, reliable, and performant solution for instant messaging with special consideration for high fan-out scenarios. The architecture leverages modern technologies and patterns to ensure the system can handle millions of users while maintaining low latency and high availability.

Key design decisions:
1. **Microservices architecture** for scalability and maintainability
2. **Event-driven design** for real-time features
3. **Tiered fanout strategy** for handling large groups efficiently
4. **Kubernetes deployment** for container orchestration
5. **Comprehensive testing** for reliability assurance

The system is designed to be production-ready with proper monitoring, security, and operational considerations.