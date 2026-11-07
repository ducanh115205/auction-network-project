package com.javaweb.repository;

import com.javaweb.entity.Notification;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    List<Notification> findByReceiverIdOrderByCreatedAtDesc(Long receiverId);

    List<Notification> findByReceiverIdOrReceiverIsNullOrderByCreatedAtDesc(Long receiverId);
}
