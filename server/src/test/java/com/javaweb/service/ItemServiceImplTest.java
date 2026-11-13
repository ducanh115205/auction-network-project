package com.javaweb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.javaweb.customExceptions.DataNotFoundException;
import com.javaweb.entity.Item;
import com.javaweb.entity.ItemImage;
import com.javaweb.entity.User;
import com.javaweb.model.request.ItemRequest;
import com.javaweb.repository.ItemRepository;
import com.javaweb.repository.AuctionRepository;
import com.javaweb.repository.BidRepository;
import com.javaweb.repository.NotificationRepository;
import com.javaweb.repository.UserRepository;
import com.javaweb.security.SecurityContextCurrentUserProvider;
import com.javaweb.config.ModelMapperConfig;
import com.javaweb.service.impl.AuctionServiceImpl;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

class ItemServiceImplTest {
    private final ItemRepository itemRepository = mock(ItemRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final SecurityContextCurrentUserProvider currentUserProvider =
            mock(SecurityContextCurrentUserProvider.class);
    private final AuctionServiceImpl itemService = new AuctionServiceImpl(
            mock(AuctionRepository.class), mock(BidRepository.class), itemRepository,
            mock(NotificationRepository.class), userRepository, currentUserProvider,
            new ModelMapperConfig().modelMapper(), mock(ApplicationEventPublisher.class));

    @Test
    void createItemUsesCurrentAdminAndCreatesImages() {
        User admin = new User();
        admin.setId(2L);
        admin.setUsername("admin");
        ItemRequest request = new ItemRequest(
                "  Mechanical keyboard  ",
                3,
                "  New, sealed  ",
                List.of("  https://example.test/keyboard.jpg  "));

        when(currentUserProvider.getCurrentUserId()).thenReturn(Optional.of(2L));
        when(userRepository.findById(2L)).thenReturn(Optional.of(admin));
        when(itemRepository.saveAndFlush(any(Item.class))).thenAnswer(invocation -> {
            Item saved = invocation.getArgument(0);
            saved.setId(10L);
            return saved;
        });

        var result = itemService.createItem(request);

        ArgumentCaptor<Item> captor = ArgumentCaptor.forClass(Item.class);
        verify(itemRepository).saveAndFlush(captor.capture());
        Item saved = captor.getValue();
        assertThat(saved.getOwner()).isSameAs(admin);
        assertThat(saved.getName()).isEqualTo("Mechanical keyboard");
        assertThat(saved.getQuantity()).isEqualTo(3);
        assertThat(saved.getDescription()).isEqualTo("New, sealed");
        assertThat(saved.getImages()).hasSize(1);
        assertThat(saved.getImages().getFirst().getItem()).isSameAs(saved);
        assertThat(saved.getImages().getFirst().getImageSource())
                .isEqualTo("https://example.test/keyboard.jpg");
        assertThat(result).isEqualTo("Tạo item thành công");
    }

    @Test
    void createItemRejectsUnknownCurrentUser() {
        ItemRequest request = new ItemRequest("Keyboard", 1, null, null);
        when(currentUserProvider.getCurrentUserId()).thenReturn(Optional.of(999L));
        when(userRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> itemService.createItem(request))
                .isInstanceOf(DataNotFoundException.class)
                .hasMessage("Không tìm thấy người tạo item");
    }

    @Test
    void getItemReturnsItemsOwnedByCurrentUser() {
        Item item = new Item();
        item.setId(10L);
        item.setName("Laptop");
        item.setQuantity(1);
        item.setDescription("Used laptop");
        ItemImage image = new ItemImage();
        image.setImageSource("https://example.test/laptop.jpg");
        item.setImages(List.of(image));

        when(currentUserProvider.getCurrentUserId()).thenReturn(Optional.of(1L));
        when(itemRepository.findByOwnerId(1L)).thenReturn(List.of(item));

        var result = itemService.getItems();

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().getId()).isEqualTo(10L);
        assertThat(result.getFirst().getName()).isEqualTo("Laptop");
        assertThat(result.getFirst().getImages())
                .containsExactly("https://example.test/laptop.jpg");
        verify(itemRepository).findByOwnerId(1L);
    }
}
