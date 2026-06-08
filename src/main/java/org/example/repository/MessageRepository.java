package org.example.repository;

import org.example.model.Message;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Repository
public interface MessageRepository extends JpaRepository<Message, String> {
    List<Message> findByReceiverIdOrderByTimestampDesc(String receiverId);
    
    // Alias for the old findByReceiverId to include sorting
    default List<Message> findByReceiverId(String receiverId) {
        return findByReceiverIdOrderByTimestampDesc(receiverId);
    }

    List<Message> findBySenderIdOrderByTimestampDesc(String senderId);
    
    default List<Message> findBySenderId(String senderId) {
        return findBySenderIdOrderByTimestampDesc(senderId);
    }
    
    @Query("SELECT COUNT(m) FROM Message m WHERE m.receiverId = ?1 AND m.read = false")
    long countUnread(String userId);
    
    @Modifying
    @Transactional
    @Query("UPDATE Message m SET m.read = true WHERE m.receiverId = ?1")
    void markAllAsRead(String userId);
}
