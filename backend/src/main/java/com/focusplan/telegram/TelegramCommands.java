package com.focusplan.telegram;

import com.focusplan.common.error.ApiException;
import com.focusplan.focus.FocusDtos.SessionResponse;
import com.focusplan.focus.FocusDtos.StartSessionRequest;
import com.focusplan.focus.FocusService;
import com.focusplan.focus.FocusStatus;
import com.focusplan.planner.DateRange;
import com.focusplan.planner.PlannerDtos.TaskRequest;
import com.focusplan.planner.PlannerDtos.TaskResponse;
import com.focusplan.planner.TaskService;
import com.focusplan.planner.TaskStatus;
import com.focusplan.stats.StatsService;
import com.focusplan.telegram.TelegramLinks.Link;
import com.focusplan.user.UserService;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Turns a chat message into an answer, going through the same services as the website. */
@Service
public class TelegramCommands {

    private final TelegramLinks links;
    private final TelegramProperties props;
    private final FocusService focus;
    private final TaskService tasks;
    private final StatsService stats;
    private final UserService users;
    private final Clock clock;

    public TelegramCommands(TelegramLinks links, TelegramProperties props, FocusService focus, TaskService tasks,
            StatsService stats, UserService users, Clock clock) {
        this.links = links;
        this.props = props;
        this.focus = focus;
        this.tasks = tasks;
        this.stats = stats;
        this.users = users;
        this.clock = clock;
    }

    /** "/Start@FocusPlanBot essay 25" as "start". Anything that isn't a command is "". */
    static String commandOf(String text) {
        if (!text.startsWith("/")) return "";
        return text.substring(1).split("[\\s@]", 2)[0].toLowerCase(Locale.ROOT);
    }

    private static String argsOf(String text) {
        String[] parts = text.split("\\s+", 2);
        return parts.length < 2 ? "" : parts[1].strip();
    }

    public String answer(long chatId, String message) {
        String text = message.strip();
        String command = commandOf(text);
        String args = argsOf(text);
        try {
            if (command.equals("start") && args.startsWith(TelegramLinks.CODE_PREFIX)) {
                return link(chatId, args);
            }
            Optional<Link> link = links.ofChat(chatId);
            if (link.isEmpty()) {
                return Messages.notLinked(props.siteUrl());
            }
            UUID userId = link.get().userId();
            return switch (command) {
                case "start" -> args.isEmpty() ? Messages.help() : start(userId, args);
                case "stop" -> stop(userId);
                case "today" -> today(userId);
                case "unlink" -> {
                    links.unlink(userId);
                    yield "Disconnected. You won't get messages here any more. You can connect again from Connections in FocusPlan.";
                }
                case "help" -> Messages.help();
                default -> "I didn't get that.\n\n" + Messages.help();
            };
        } catch (ApiException e) {
            return e.getMessage(); // Written for users already.
        }
    }

    private String link(long chatId, String code) {
        return links.redeem(code, chatId)
                .map(userId -> "Connected to FocusPlan as " + Messages.maskEmail(users.getById(userId).email())
                        + ". Not your account? Send /unlink.\n\n" + Messages.help()
                        + "\n\nI'll also check in every evening. Change the time or turn it off in Settings.")
                .orElse("That link has expired or was already used. Get a new one in FocusPlan, under Connections.");
    }

    private String start(UUID userId, String args) {
        Optional<SessionResponse> current = focus.current(userId);
        if (current.isPresent()) {
            return "You're already on " + describe(userId, current.get()) + ". Send /stop first.";
        }
        LocalDate today = localDay(userId);
        List<TaskResponse> open = tasks.list(userId, DateRange.of(today, today)).stream()
                .filter(t -> t.status() == TaskStatus.TODO).toList();
        StartRequest request = StartRequest.parse(args, open);
        TaskResponse task = request.existing() != null ? request.existing()
                : tasks.create(userId, new TaskRequest(request.newTitle(), null, today, request.minutes(), null, null));
        SessionResponse session = focus.start(userId, new StartSessionRequest(task.id(), request.minutes()));
        links.trackSession(userId, session.id());
        return (request.existing() == null ? "Added to today and started: " : "Started: ") + Messages.shorten(task.title())
                + ", " + Messages.duration(request.minutes()) + ".\nI'll tell you when time's up. Send /stop to finish.";
    }

    private String stop(UUID userId) {
        Optional<SessionResponse> current = focus.current(userId);
        if (current.isEmpty()) {
            return "Nothing is running. Start with /start <task> <minutes>.";
        }
        SessionResponse ended = focus.end(userId, current.get().id());
        links.trackSession(userId, null);
        return "Stopped: " + Messages.duration(ended.focusedSeconds() / 60) + " on " + title(userId, ended)
                + ".\nFocused today: " + Messages.duration(stats.today(userId).focusMinutes());
    }

    private String today(UUID userId) {
        LocalDate today = localDay(userId);
        return Messages.today(tasks.list(userId, DateRange.of(today, today)), stats.today(userId),
                focus.current(userId).map(s -> describe(userId, s)).orElse(null));
    }

    private String describe(UUID userId, SessionResponse session) {
        String planned = session.plannedMinutes() == null ? "" : " of " + Messages.duration(session.plannedMinutes());
        return title(userId, session) + ", " + Messages.duration(session.focusedSeconds() / 60) + planned
                + (session.status() == FocusStatus.PAUSED ? " (paused)" : "");
    }

    private String title(UUID userId, SessionResponse session) {
        return session.taskId() == null ? "a session without a task"
                : Messages.shorten(tasks.get(userId, session.taskId()).title());
    }

    private LocalDate localDay(UUID userId) {
        return clock.instant().atZone(users.zoneOf(userId)).toLocalDate();
    }
}
