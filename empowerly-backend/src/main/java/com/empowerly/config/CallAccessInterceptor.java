package com.empowerly.config;

import com.empowerly.model.User;
import com.empowerly.repository.UserRepository;
import com.empowerly.service.MeetingService;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Guards live calls. Connecting needs a valid sign-in token, and only people in a meeting may listen to it or
 * send to it. Browsers can't add headers to the WebSocket handshake, so the token arrives in the STOMP CONNECT frame.
 */
@Component
@RequiredArgsConstructor
public class CallAccessInterceptor implements ChannelInterceptor {

    private static final Pattern LISTEN = Pattern.compile("/topic/meeting/([^/]+)");
    private static final Pattern SEND = Pattern.compile("/app/meeting/([^/]+)/(offer|answer|ice-candidate|join|leave)");

    private final JwtUtil jwtUtil;
    private final UserRepository userRepository;
    private final MeetingService meetingService;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor frame = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (frame == null) {
            return message;
        }
        SimpMessageType type = frame.getMessageType();
        if (type == SimpMessageType.CONNECT) {
            frame.setUser(signIn(frame.getFirstNativeHeader("Authorization")));
        } else if (type == SimpMessageType.SUBSCRIBE) {
            requireMember(frame, LISTEN);
        } else if (type == SimpMessageType.MESSAGE) {
            requireMember(frame, SEND);
        }
        return message;
    }

    private Principal signIn(String header) {
        String token = header != null && header.startsWith("Bearer ") ? header.substring(7) : null;
        if (token == null || !jwtUtil.validateToken(token)) {
            throw new AccessDeniedException("Sign in to join a call");
        }
        User user = userRepository.findById(jwtUtil.getUserIdFromToken(token))
                .filter(u -> jwtUtil.isStillSignedIn(token, u))
                .orElseThrow(() -> new AccessDeniedException("Sign in to join a call"));
        return new UsernamePasswordAuthenticationToken(user.getId(), null, List.of());
    }

    private void requireMember(StompHeaderAccessor frame, Pattern allowed) {
        Principal user = frame.getUser();
        String destination = frame.getDestination();
        Matcher match = allowed.matcher(destination == null ? "" : destination);
        if (user == null || !match.matches() || !meetingService.isMember(match.group(1), user.getName())) {
            throw new AccessDeniedException("You are not part of this call");
        }
    }
}
