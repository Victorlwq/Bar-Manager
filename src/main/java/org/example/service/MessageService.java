package org.example.service;

import org.example.model.Message;
import org.example.model.User;
import org.example.repository.MessageRepository;
import org.example.config.RabbitMQConfig;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class MessageService {
    private final MessageRepository messageRepository;
    private final RabbitTemplate rabbitTemplate;

    public MessageService(MessageRepository messageRepository, RabbitTemplate rabbitTemplate) {
        this.messageRepository = messageRepository;
        this.rabbitTemplate = rabbitTemplate;
    }

    /**
     * 发送用户消息（会向受影响的用户展示，并作为日志保留）
     */
    public void sendNotification(String senderId, String senderNickname, String receiverId, String icon, String content) {
        Message msg = new Message();
        msg.setSenderId(senderId);
        msg.setSenderNickname(senderNickname);
        msg.setReceiverId(receiverId);
        msg.setType("NOTIFICATION");
        msg.setIcon(icon);
        msg.setContent(content);
        messageRepository.save(msg);
        
        // 异步发送到 RabbitMQ 记录日志文件
        sendToRabbitMQ(msg);
    }

    /**
     * 记录操作日志（主要供管理员查看，不会主动推给特定用户的“我的消息”列表，除非 receiverId 也被设置）
     */
    public void logAction(String senderId, String senderNickname, String content) {
        Message msg = new Message();
        msg.setSenderId(senderId);
        msg.setSenderNickname(senderNickname);
        msg.setType("ACTION");
        msg.setIcon("⚙️");
        msg.setContent(content);
        messageRepository.save(msg);
        
        // 异步发送到 RabbitMQ 记录日志文件
        sendToRabbitMQ(msg);
    }

    /**
     * 发送系统全局消息
     */
    public void sendSystemMessage(String content) {
        Message msg = new Message();
        msg.setSenderId("SYSTEM");
        msg.setSenderNickname("系统");
        msg.setType("SYSTEM");
        msg.setIcon("📢");
        msg.setContent(content);
        messageRepository.save(msg);
        
        // 异步发送到 RabbitMQ 记录日志文件
        sendToRabbitMQ(msg);
    }

    private void sendToRabbitMQ(Message message) {
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.LOG_EXCHANGE, RabbitMQConfig.LOG_ROUTING_KEY, message);
        } catch (Exception e) {
            // 如果 RabbitMQ 发送失败，记录到标准错误日志，不影响主流程
            System.err.println("[RabbitMQ Error] Failed to send log message: " + e.getMessage());
        }
    }

    public List<Message> getMessagesForUser(String userId) {
        return messageRepository.findByReceiverId(userId);
    }

    public List<Message> getLogsByMarketer(String marketerId) {
        return messageRepository.findBySenderId(marketerId);
    }

    public List<Message> getAllLogs() {
        return messageRepository.findAll();
    }

    public long getUnreadCount(String userId) {
        return messageRepository.countUnread(userId);
    }

    public void markAsRead(String userId) {
        messageRepository.markAllAsRead(userId);
    }
}
