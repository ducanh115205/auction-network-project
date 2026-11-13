package com.javaweb.tcpserver.broadcast;

import com.javaweb.tcpserver.event.AuctionEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
@Slf4j
public class AuctionEventListener {
    private final AuctionBroadcaster broadcaster;

    // Rollback or publication outside a transaction will not trigger this listener.
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAuctionEvent(AuctionEvent event) {
        try {
            broadcaster.broadcast(event);
        } catch (RuntimeException e) {
            // The database has committed; a notification failure must not turn success into a bid error.
            log.error("Could not broadcast {} for auction {} after commit",
                    event.getEventType(), event.getAuctionId(), e);
        }
    }
}
