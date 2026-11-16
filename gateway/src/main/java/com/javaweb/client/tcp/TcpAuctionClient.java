package com.javaweb.client.tcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.javaweb.client.protocol.TcpMessageDecoder;
import com.javaweb.client.protocol.TcpMessageEncoder;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Objects;

public class TcpAuctionClient implements AutoCloseable {
    private final Socket socket;
    private final DataInputStream input;
    private final DataOutputStream output;
    private final TcpMessageEncoder encoder;
    private final TcpMessageDecoder decoder;

    public TcpAuctionClient(
            String host,
            int port,
            int connectTimeoutMillis,
            TcpMessageEncoder encoder,
            TcpMessageDecoder decoder
    ) throws IOException {
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("Host không được để trống");
        }

        if (port < 1 || port > 65_535 || connectTimeoutMillis <= 0) {
            throw new IllegalArgumentException("Port hoặc timeout không hợp lệ");
        }

        this.encoder = Objects.requireNonNull(encoder, "encoder");
        this.decoder = Objects.requireNonNull(decoder, "decoder");
        this.socket = new Socket();

        try {
            // Chờ kết nối tối đa connectTimeoutMillis mili giây.
            socket.connect(new InetSocketAddress(host, port), connectTimeoutMillis);
            this.input = new DataInputStream(socket.getInputStream());
            this.output = new DataOutputStream(socket.getOutputStream());

        } catch (IOException | RuntimeException e) {
            // Nếu mở kết nối hoặc stream thất bại, đóng socket đã tạo.
            try {
                socket.close();
            } catch (IOException closeError) {
                e.addSuppressed(closeError);
            }

            throw e;
        }
    }

    public void send(JsonNode message) throws IOException {
        encoder.encode(output, message);
    }

    public synchronized JsonNode receive() throws IOException {
        return decoder.decode(input);
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
