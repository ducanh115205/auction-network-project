package com.javaweb.tcpserver;

import static org.junit.jupiter.api.Assertions.*;

import com.javaweb.tcpserver.room.AuctionRoomManager;
import com.javaweb.tcpserver.session.ClientSession;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class AuctionRoomManagerTest {
    @Test
    void roomsAreIsolatedAndRepeatedJoinLeaveAreSafe() throws Exception {
        AuctionRoomManager manager = new AuctionRoomManager();
        try (ClientSession a = new ClientSession(new Socket());
                ClientSession b = new ClientSession(new Socket())) {
            assertTrue(manager.joinRoom(101L, a));
            assertFalse(manager.joinRoom(101L, a));
            manager.joinRoom(102L, b);
            assertEquals(Set.of(a), manager.getMembers(101L));
            assertEquals(Set.of(b), manager.getMembers(102L));

            Set<ClientSession> snapshot = manager.getMembers(101L);
            assertThrows(UnsupportedOperationException.class, snapshot::clear);
            assertTrue(manager.leaveRoom(101L, a));
            assertFalse(manager.leaveRoom(101L, a));
            assertTrue(manager.getMembers(101L).isEmpty());
            assertEquals(Set.of(a), snapshot);
            assertEquals(Set.of(b), manager.getMembers(102L));
            manager.leaveAll(b);
        }
    }

    @Test
    void disconnectRemovesAllMembershipsWithoutRemovingOtherClients() throws Exception {
        AuctionRoomManager manager = new AuctionRoomManager();
        try (ClientSession a = new ClientSession(new Socket());
                ClientSession b = new ClientSession(new Socket())) {
            manager.joinRoom(101L, a);
            manager.joinRoom(102L, a);
            manager.joinRoom(101L, b);
            a.close();
            manager.leaveAll(a);
            manager.leaveAll(a);

            assertEquals(Set.of(b), manager.getMembers(101L));
            assertTrue(manager.getMembers(102L).isEmpty());
            assertThrows(IllegalStateException.class, () -> manager.joinRoom(101L, a));
            assertThrows(IllegalArgumentException.class, () -> manager.joinRoom(0L, b));
            manager.leaveAll(b);
        }
    }

    @Test
    void concurrentJoinAndLeaveKeepEveryRemainingMember() throws Exception {
        AuctionRoomManager manager = new AuctionRoomManager();
        var sessions = new ArrayList<ClientSession>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            CountDownLatch start = new CountDownLatch(1);
            var tasks = new ArrayList<Future<?>>();
            for (int i = 0; i < 50; i++) {
                ClientSession session = new ClientSession(new Socket());
                sessions.add(session);
                tasks.add(executor.submit(() -> {
                    start.await();
                    manager.joinRoom(101L, session);
                    manager.joinRoom(102L, session);
                    manager.leaveRoom(101L, session);
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> task : tasks) {
                task.get(5, TimeUnit.SECONDS);
            }
            assertTrue(manager.getMembers(101L).isEmpty());
            assertEquals(Set.copyOf(sessions), manager.getMembers(102L));
        } finally {
            for (ClientSession session : sessions) {
                session.close();
                manager.leaveAll(session);
            }
        }
        assertTrue(manager.getMembers(102L).isEmpty());
    }
}
