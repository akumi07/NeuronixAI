package com.neuronix.user;

import com.neuronix.chat.ConversationService;
import com.neuronix.document.service.DocumentService;
import com.neuronix.exception.CurrentPasswordIncorrectException;
import com.neuronix.security.CurrentUserService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
class UserDataService {

    private static final Logger log = LoggerFactory.getLogger(UserDataService.class);

    private final CurrentUserService currentUser;
    private final UserService users;
    private final DocumentService documents;
    private final ConversationService conversations;
    private final JdbcTemplate jdbc;

    /**
     * Deletes everything the user has stored; the account itself stays. The files go first, because only they can fail:
     * the user can then simply try again. Token usage is kept, or this would reset the daily limit.
     */
    void deleteAll(String password) {
        User user = currentUser.getCurrentUser();
        if (!users.hasPassword(user, password)) {
            throw new CurrentPasswordIncorrectException();
        }
        documents.deleteAll();
        conversations.deleteAll();
        jdbc.update("DELETE FROM knowledge_bases WHERE user_id = ?", user.getId());
        jdbc.update("DELETE FROM notifications WHERE user_id = ?", user.getId());
        log.info("User {} deleted all their data", user.getId());
    }
}
