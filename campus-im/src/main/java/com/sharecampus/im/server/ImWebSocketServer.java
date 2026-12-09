package com.sharecampus.im.server;

import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.*;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import io.netty.handler.stream.ChunkedWriteHandler;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Component
public class ImWebSocketServer {

    @org.springframework.beans.factory.annotation.Autowired
    private com.sharecampus.common.security.JwtTokenProvider jwt;
    @org.springframework.beans.factory.annotation.Autowired
    private com.sharecampus.im.service.ImService imService;

    @Value("${im.websocket.port:9090}")
    private int port;

    private EventLoopGroup bossGroup;
    private EventLoopGroup workerGroup;
    public static final ConcurrentHashMap<Long, Channel> USER_CHANNELS = new ConcurrentHashMap<>();

    @PostConstruct
    public void start() throws InterruptedException {
        bossGroup = new NioEventLoopGroup(1);
        workerGroup = new NioEventLoopGroup();

        new Thread(() -> {
            try {
                ServerBootstrap bootstrap = new ServerBootstrap();
                bootstrap.group(bossGroup, workerGroup)
                        .channel(NioServerSocketChannel.class)
                        .childHandler(new ChannelInitializer<SocketChannel>() {
                            @Override
                            protected void initChannel(SocketChannel ch) {
                                ch.pipeline()
                                        .addLast(new HttpServerCodec())
                                        .addLast(new ChunkedWriteHandler())
                                        .addLast(new HttpObjectAggregator(65536))
                                        .addLast(new WebSocketServerProtocolHandler("/ws"))
                                        .addLast(new ImMessageHandler(jwt, imService));
                            }
                        });
                ChannelFuture future = bootstrap.bind(port).sync();
                log.info("IM WebSocket 启动: port={}", port);
                future.channel().closeFuture().sync();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }).start();
    }

    @PreDestroy
    public void stop() {
        if (bossGroup != null) bossGroup.shutdownGracefully();
        if (workerGroup != null) workerGroup.shutdownGracefully();
    }

    /** 消息处理器 — JSON 格式: {"receiverId":10001,"content":"hello"} */
    public static class ImMessageHandler extends SimpleChannelInboundHandler<TextWebSocketFrame> {
        private final com.sharecampus.common.security.JwtTokenProvider jwt;
        private final com.sharecampus.im.service.ImService service;
        private String token;
        public ImMessageHandler(com.sharecampus.common.security.JwtTokenProvider jwt,
                com.sharecampus.im.service.ImService service) {
            this.jwt = jwt;
            this.service = service;
        }
        @Override
        protected void channelRead0(ChannelHandlerContext context, TextWebSocketFrame frame) {
            try {
                var data = cn.hutool.json.JSONUtil.parseObj(frame.text());
                if (data.containsKey("token")) token = data.getStr("token");
                if (token == null || !jwt.validateToken(token) || jwt.isRefreshToken(token)) {
                    context.close();
                    return;
                }
                com.sharecampus.common.security.UserContext.set(jwt.parseToken(token));
                if (!data.containsKey("sessionId")) {
                    context.writeAndFlush(new TextWebSocketFrame("{\"status\":\"authenticated\"}"));
                    return;
                }
                var input = cn.hutool.json.JSONUtil.toBean(data, com.sharecampus.im.entity.ImMessage.class);
                var saved = service.saveMessage(input);
                context.writeAndFlush(new TextWebSocketFrame(cn.hutool.json.JSONUtil.toJsonStr(saved)));
            } catch (Exception failure) {
                context.writeAndFlush(new TextWebSocketFrame("{\"error\":\"消息发送失败\"}"));
            } finally {
                com.sharecampus.common.security.UserContext.clear();
            }
        }
    }
}
