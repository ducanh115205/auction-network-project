package com.javaweb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.javaweb.config.ModelMapperConfig;
import com.javaweb.customExceptions.DataNotFoundException;
import com.javaweb.entity.Notification;
import com.javaweb.entity.User;
import com.javaweb.model.request.NotificationRequest;
import com.javaweb.repository.NotificationRepository;
import com.javaweb.repository.AuctionRepository;
import com.javaweb.repository.BidRepository;
import com.javaweb.repository.ItemRepository;
import com.javaweb.repository.UserRepository;
import com.javaweb.security.SecurityContextCurrentUserProvider;
import com.javaweb.service.impl.AuctionServiceImpl;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

class NotificationServiceImplTest {
    private final NotificationRepository notificationRepository = mock(NotificationRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final SecurityContextCurrentUserProvider currentUserProvider =
            mock(SecurityContextCurrentUserProvider.class);
    private final AuctionServiceImpl notificationService = new AuctionServiceImpl(
            mock(AuctionRepository.class), mock(BidRepository.class), mock(ItemRepository.class),
            notificationRepository, userRepository, currentUserProvider,
            new ModelMapperConfig().modelMapper(), mock(ApplicationEventPublisher.class));

    @Test
    void getNotificationUsesCurrentUserAndReturnsPrivateAndGlobalNotifications() {
        User currentUser = user(1L, "alice");
        User admin = user(2L, "admin");
        Notification notification = new Notification();
        notification.setId(10L);
        notification.setSender(admin);
        notification.setReceiver(currentUser);
        notification.setTitle("Auction ended");
        notification.setContent("You won the auction");
        notification.setCreatedAt(LocalDateTime.of(2026, 11, 2, 10, 0));

        when(currentUserProvider.getCurrentUserId()).thenReturn(Optional.of(1L));
        when(notificationRepository.findByReceiverIdOrReceiverIsNullOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(notification));

        var result = notificationService.getNotifications();

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().getId()).isEqualTo(10L);
        assertThat(result.getFirst().getSenderUsername()).isEqualTo("admin");
        assertThat(result.getFirst().getTitle()).isEqualTo("Auction ended");
        verify(notificationRepository)
                .findByReceiverIdOrReceiverIsNullOrderByCreatedAtDesc(1L);
    }

    @Test
    void createNotificationUsesCurrentAdminAndSpecifiedReceiver() {
        User admin = user(2L, "admin");
        User receiver = user(1L, "alice");
        NotificationRequest request =
                new NotificationRequest("  Auction ended  ", "  You won the auction  ");

        when(currentUserProvider.getCurrentUserId()).thenReturn(Optional.of(2L));
        when(userRepository.findById(2L)).thenReturn(Optional.of(admin));
        when(userRepository.findById(1L)).thenReturn(Optional.of(receiver));
        when(notificationRepository.saveAndFlush(org.mockito.ArgumentMatchers.any(Notification.class)))
                .thenAnswer(invocation -> {
                    Notification saved = invocation.getArgument(0);
                    saved.setId(10L);
                    saved.setCreatedAt(LocalDateTime.of(2026, 11, 2, 11, 0));
                    return saved;
                });

        var result = notificationService.createNotification(request, 1L);

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getSender()).isSameAs(admin);
        assertThat(captor.getValue().getReceiver()).isSameAs(receiver);
        assertThat(captor.getValue().getTitle()).isEqualTo("Auction ended");
        assertThat(captor.getValue().getContent()).isEqualTo("You won the auction");
        assertThat(result).isEqualTo("Tạo thông báo thành công");
    }

    @Test
    void createNotificationWithNullReceiverCreatesGlobalNotification() {
        User admin = user(2L, "admin");
        NotificationRequest request = new NotificationRequest("Maintenance", "At 23:00");

        when(currentUserProvider.getCurrentUserId()).thenReturn(Optional.of(2L));
        when(userRepository.findById(2L)).thenReturn(Optional.of(admin));
        when(notificationRepository.saveAndFlush(org.mockito.ArgumentMatchers.any(Notification.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        notificationService.createNotification(request, null);

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getReceiver()).isNull();
    }

    @Test
    void createNotificationRejectsUnknownReceiver() {
        User admin = user(2L, "admin");
        NotificationRequest request = new NotificationRequest("Title", "Content");

        when(currentUserProvider.getCurrentUserId()).thenReturn(Optional.of(2L));
        when(userRepository.findById(2L)).thenReturn(Optional.of(admin));
        when(userRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> notificationService.createNotification(request, 999L))
                .isInstanceOf(DataNotFoundException.class)
                .hasMessage("Không tìm thấy người nhận");
    }

    private static User user(Long id, String username) {
        User user = new User();
        user.setId(id);
        user.setUsername(username);
        return user;
    }
}
