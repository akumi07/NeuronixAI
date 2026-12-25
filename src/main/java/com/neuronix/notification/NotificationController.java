package com.neuronix.notification;

import com.neuronix.security.CurrentUserService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
class NotificationController {

    private final NotificationStore store;
    private final NotificationService service;
    private final NotificationStreams streams;
    private final CurrentUserService currentUser;

    record UnreadCount(int unread) {
    }

    /** Newest first. The X-Has-More header says whether another page exists. */
    @GetMapping
    ResponseEntity<List<NotificationResponse>> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        List<NotificationResponse> found = store.find(userId(), size + 1, (long) page * size);
        return ResponseEntity.ok()
                .header("X-Has-More", String.valueOf(found.size() > size))
                .body(found.subList(0, Math.min(size, found.size())));
    }

    @GetMapping("/unread-count")
    UnreadCount unreadCount() {
        return new UnreadCount(store.countUnread(userId()));
    }

    /** Marks a notification and all older ones as read. */
    @PostMapping("/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void markRead(@RequestParam long upToId) {
        store.markRead(userId(), upToId);
    }

    @GetMapping("/preferences")
    Map<NotificationType, Boolean> preferences() {
        return service.preferences(userId());
    }

    @PutMapping("/preferences")
    Map<NotificationType, Boolean> changePreferences(
            @RequestBody Map<NotificationType, @NotNull Boolean> preferences) {
        return service.changePreferences(userId(), preferences);
    }

    /** Sends "connected" once, then "notification" events. After "connected", read the list again. */
    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter stream(HttpServletResponse response) {
        response.setHeader("X-Accel-Buffering", "no"); // nginx would hold events back
        return streams.open(userId());
    }

    private Long userId() {
        return currentUser.getCurrentUser().getId();
    }
}
