package org.example.service;

import com.rabbitmq.client.Channel;
import org.example.config.RabbitMQConfig;
import org.example.model.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Service;

import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

@Service
public class LogConsumer {

    private static final Logger logger = LoggerFactory.getLogger(LogConsumer.class);
    private static final String LOG_FILE = "logs/business.log";
    private static final DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @RabbitListener(queues = RabbitMQConfig.LOG_QUEUE)
    public void receiveLog(Message message, Channel channel, @Header(AmqpHeaders.DELIVERY_TAG) long tag) throws IOException {
        logger.info("Received log message from RabbitMQ: {}", message.getContent());

        boolean success = false;
        try {
            // 记录日志到文件
            writeLogToFile(message);
            success = true;
        } catch (Exception e) {
            logger.error("Failed to write log to file: {}", e.getMessage());
            // 如果失败，且不重试，可以拒绝并丢弃，或者重新入队
            channel.basicNack(tag, false, true); // requeue = true
        }

        if (success) {
            // 手动 ACK
            try {
                channel.basicAck(tag, false);
                logger.info("Successfully processed and ACKed message with tag: {}", tag);
            } catch (IOException e) {
                logger.error("Failed to ACK message: {}", e.getMessage());
            }
        }
    }

    private synchronized void writeLogToFile(Message message) throws IOException {
        String content = message.getContent();
        if (content == null || content.trim().isEmpty()) return;

        // 1. 严格过滤：必须包含中文字符 (过滤掉纯系统英文日志)
        if (!containsChinese(content)) {
            return;
        }

        // 2. 业务过滤逻辑：只记录订台、注册、绑定等核心业务日志
        boolean isBusinessLog = false;
        
        // 明确的业务动作关键词
        if (content.contains("加入了台位") || 
            content.contains("离开了台位") || 
            content.contains("新玩家注册成功") || 
            content.contains("成功绑定营销组") || 
            content.contains("验证了玩家") ||
            content.contains("移动到台位") ||
            content.contains("核销成功")) {
            isBusinessLog = true;
        }
        
        // 3. 排除系统级日志 (如果是系统自动触发且非上述明确动作)
        if ("SYSTEM".equals(message.getSenderId()) && !isBusinessLog) {
            return;
        }

        if (!isBusinessLog) {
            return;
        }

        // 确保 logs 目录存在
        java.io.File dir = new java.io.File("logs");
        if (!dir.exists()) dir.mkdirs();

        try (FileWriter fw = new FileWriter(LOG_FILE, true);
             PrintWriter pw = new PrintWriter(fw)) {
            
            String time = LocalDateTime.ofInstant(Instant.ofEpochMilli(message.getTimestamp()), ZoneId.systemDefault())
                    .format(formatter);
            
            // 格式化输出：[时间] [操作人] 内容
            String logLine = String.format("[%s] [%s] %s",
                    time,
                    message.getSenderNickname(),
                    content);
            
            pw.println(logLine);
        }
    }

    private boolean containsChinese(String str) {
        if (str == null) return false;
        for (char c : str.toCharArray()) {
            if (Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN) {
                return true;
            }
        }
        return false;
    }
}
