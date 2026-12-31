package com.neuronix.chat;

import com.neuronix.agent.AiServiceProperties;
import com.neuronix.agent.TurnEvent;
import com.neuronix.agent.TurnRequest;
import com.neuronix.chat.dto.ChatRequest;
import com.neuronix.chat.dto.ChatResponse;
import com.neuronix.chat.dto.MessageResponse;
import com.neuronix.document.entity.Document;
import com.neuronix.document.repository.DocumentRepository;
import com.neuronix.exception.ConflictException;
import com.neuronix.exception.ConversationNotFoundException;
import com.neuronix.notification.NotificationEvent;
import com.neuronix.notification.NotificationType;
import com.neuronix.usage.UsageService;
import com.neuronix.user.User;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Saves questions and answers. Each method is one short transaction; none is open while the agents work. */
@Service
@RequiredArgsConstructor
class TurnStore {

    /** Older messages are not sent to the agents, so the cost of a turn stays bounded. */
    private static final int HISTORY_LIMIT = 20;
    private static final int TITLE_LENGTH = 50;
    private static final int CHARS_PER_TOKEN = 4;
    private static final Pattern CONTINUE = Pattern.compile(
            "\\s*(please\\s+)?(continue|go on|keep going|carry on|resume)(\\s+please)?[\\s.!]*", Pattern.CASE_INSENSITIVE);
    private static final Duration GRACE = Duration.ofMinutes(1);

    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final DocumentRepository documents;
    private final AttachmentStore attachments;
    private final UsageService usage;
    private final AiServiceProperties aiService;
    private final ApplicationEventPublisher events;

    /** The lock on the conversation makes sure that only one question at a time is answered in it. */
    @Transactional
    public Turn start(User user, ChatRequest request) {
        usage.requireTokensLeft(user.getId());
        boolean isNew = request.conversationId() == null;
        Conversation conversation = isNew
                ? conversations.save(new Conversation(user, titleFrom(request.message())))
                : conversations.findLockedByIdAndUser(request.conversationId(), user)
                        .orElseThrow(() -> new ConversationNotFoundException("Conversation not found"));
        List<Message> newestFirst = isNew ? List.of() : messages.findByConversationAndIdLessThanOrderByIdDesc(
                conversation, Long.MAX_VALUE, PageRequest.of(0, HISTORY_LIMIT)).getContent();
        boolean resume = !newestFirst.isEmpty() && canContinue(newestFirst.getFirst())
                && CONTINUE.matcher(request.message()).matches();

        if (request.attachments() != null) {
            attachments.replace(conversation.getId(), user.getId(), request.attachments());
        }
        List<Long> documentIds = attachments.readyDocuments(conversation.getId(), user.getId());

        conversation.updateTimestamp();
        Message question = messages.save(Message.question(conversation, request.message()));
        Message answer = messages.save(Message.runningAnswer(conversation));
        return new Turn(
                new TurnRequest(UUID.randomUUID().toString(), user.getId(), conversation.getId(), request.message(),
                        request.agent(), documentIds, history(newestFirst), resume, null),
                conversation.getTitle(), question.getId(), answer.getId(), isNew, null);
    }

    /** Goes on with the last answer of the conversation, in the same message. */
    @Transactional
    public Turn continueAnswer(User user, Long conversationId) {
        usage.requireTokensLeft(user.getId());
        Conversation conversation = conversations.findLockedByIdAndUser(conversationId, user)
                .orElseThrow(() -> new ConversationNotFoundException("Conversation not found"));
        List<Message> newestFirst = messages.findByConversationAndIdLessThanOrderByIdDesc(
                conversation, Long.MAX_VALUE, PageRequest.of(0, HISTORY_LIMIT + 2)).getContent();
        if (newestFirst.size() < 2 || !canContinue(newestFirst.getFirst())) {
            throw new ConflictException("NOTHING_TO_CONTINUE", "The last answer is already complete");
        }
        Message answer = newestFirst.getFirst();
        Message question = newestFirst.get(1);
        List<Long> documentIds = attachments.readyDocuments(conversationId, user.getId());
        AnswerDetails details = answer.getDetails() == null ? AnswerDetails.NONE : answer.getDetails();
        String content = answer.getContent();
        int unfinishedFrom = details.unfinishedFrom() == null
                ? 0 : Math.min(details.unfinishedFrom(), content.length());

        conversation.updateTimestamp();
        answer.markRunning();
        boolean oneAgent = details.team() == null || details.team().isEmpty();
        return new Turn(
                new TurnRequest(UUID.randomUUID().toString(), user.getId(), conversationId, question.getContent(),
                        oneAgent ? answer.getAgent() : null, documentIds,
                        history(newestFirst.subList(2, newestFirst.size())), true, content.substring(unfinishedFrom)),
                conversation.getTitle(), question.getId(), answer.getId(), false,
                new Turn.Stopped(content, unfinishedFrom, details));
    }

    private static List<TurnRequest.Past> history(List<Message> newestFirst) {
        return newestFirst.reversed().stream()
                .filter(message -> !message.getContent().isBlank())
                .map(message -> new TurnRequest.Past(
                        Message.USER.equals(message.getRole()) ? "user" : "assistant", message.getContent()))
                .toList();
    }

    /** Also repairs an answer whose server has died. The conversation remembers when its last turn began. */
    private boolean canContinue(Message last) {
        if (last.getStatus() == MessageStatus.RUNNING) {
            if (last.getConversation().getUpdatedAt().plus(aiService.turnTimeout()).plus(GRACE).isAfter(LocalDateTime.now())) {
                throw new ConflictException("CONVERSATION_BUSY", "The last message is still being answered");
            }
            last.markInterrupted();
        }
        return last.getStatus() == MessageStatus.INTERRUPTED;
    }

    @Transactional
    public ChatResponse finish(Turn turn, TurnEvent.Done done, TurnProgress progress) {
        Map<Long, String> names = documents.findByUserIdAndIdIn(turn.userId(),
                        done.citations().stream().map(TurnEvent.Citation::documentId).distinct().toList()).stream()
                .collect(Collectors.toMap(Document::getId, Document::getFileName));
        List<AnswerDetails.Citation> citations = done.citations().stream()
                .filter(citation -> names.containsKey(citation.documentId()))
                .map(citation -> new AnswerDetails.Citation(citation.number(), citation.documentId(),
                        names.get(citation.documentId()), citation.page(), citation.snippet()))
                .toList();
        usage.add(turn.userId(), done.agent(), done.usage());
        return save(turn, answer -> answer.finish(
                done.interrupted() ? MessageStatus.INTERRUPTED : MessageStatus.COMPLETED,
                progress.getKept() + done.answer(), done.agent(), done.routeReason(),
                new AnswerDetails(citations, done.sources(), done.stages(), done.team(), done.steps(),
                        done.interrupted() ? progress.getUnfinishedFrom() : null)));
    }

    /** Keeps what there is. The user can continue later. */
    @Transactional
    public ChatResponse interrupt(Turn turn, TurnProgress progress) {
        usage.add(turn.userId(), progress.getAgent(), usageOf(turn, progress));
        if (turn.stopped() != null && !progress.isWritten()) {
            return save(turn, Message::markInterrupted); // stopped again before there was anything new
        }
        AnswerDetails earlier = progress.getEarlier(); // the sources of steps that were finished before
        return save(turn, answer -> answer.finish(MessageStatus.INTERRUPTED, progress.getText().toString(),
                progress.getAgent(), progress.getRouteReason(),
                new AnswerDetails(earlier.citations(), earlier.sources(), List.copyOf(progress.getStages()),
                        progress.getTeam(), List.copyOf(progress.getSteps()), progress.getUnfinishedFrom())));
    }

    /** What the agents have reported, or an estimate if they did not get that far. */
    private static TurnEvent.Usage usageOf(Turn turn, TurnProgress progress) {
        if (progress.getUsage() != null) {
            return progress.getUsage();
        }
        long input = turn.request().message().length()
                + turn.request().history().stream().mapToLong(past -> past.content().length()).sum();
        return new TurnEvent.Usage(input / CHARS_PER_TOKEN, progress.getText().length() / CHARS_PER_TOKEN);
    }

    private ChatResponse save(Turn turn, Consumer<Message> change) {
        Message answer = messages.findById(turn.answerId())
                .orElseThrow(() -> new ConversationNotFoundException("Conversation not found")); // deleted meanwhile
        change.accept(answer);
        return new ChatResponse(turn.conversationId(), answer.getContent(), MessageResponse.of(answer));
    }

    /** For a turn without any answer, so the user can simply try again. The tokens are gone, so they count. */
    @Transactional
    public void undo(Turn turn, TurnProgress progress) {
        if (progress.getUsage() != null) {
            usage.add(turn.userId(), progress.getAgent(), progress.getUsage());
        }
        if (turn.stopped() != null) {
            messages.findById(turn.answerId()).ifPresent(Message::markInterrupted);
            return;
        }
        messages.deleteAllByIdInBatch(List.of(turn.questionId(), turn.answerId()));
        if (turn.newConversation()) {
            conversations.deleteAllByIdInBatch(List.of(turn.conversationId()));
        }
    }

    @Transactional
    public void notifyUser(Turn turn) {
        events.publishEvent(new NotificationEvent(
                turn.userId(), NotificationType.TASK_DONE, turn.conversationId(), turn.title()));
    }

    private static String titleFrom(String message) {
        String title = message.trim();
        return title.length() > TITLE_LENGTH ? title.substring(0, TITLE_LENGTH).trim() + "..." : title;
    }
}
