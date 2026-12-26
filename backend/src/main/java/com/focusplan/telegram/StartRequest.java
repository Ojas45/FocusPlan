package com.focusplan.telegram;

import com.focusplan.common.error.BadRequestException;
import com.focusplan.planner.PlannerDtos.TaskResponse;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What "/start &lt;task&gt; &lt;minutes&gt;" asks for. The task is a number from /today, or a name (or part of one). A
 * name that matches nothing becomes a new task. Pure, so every spelling is easy to test.
 *
 * @param existing an open task of today, or null
 * @param newTitle the title for a new task, or null
 */
record StartRequest(TaskResponse existing, String newTitle, int minutes) {

    static final int DEFAULT_MINUTES = 25;
    static final int MAX_MINUTES = 240;
    private static final int MAX_TITLE = 300;
    private static final Pattern WITH_MINUTES = Pattern.compile("(.+?)\\s+(\\d{1,6})\\s*(?:m|min|mins|minutes)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern NUMBER = Pattern.compile("#?(\\d{1,4})");

    /** @param open today's open tasks, in the order /today numbers them */
    static StartRequest parse(String args, List<TaskResponse> open) {
        String text = args.strip().replaceAll("\\s+", " ");
        // A task really called "Chapter 5" wins over "Chapter" for 5 minutes.
        Optional<TaskResponse> whole = open.stream().filter(t -> t.title().equalsIgnoreCase(text)).findFirst();
        if (whole.isPresent()) {
            return new StartRequest(whole.get(), null, DEFAULT_MINUTES);
        }
        String task = text;
        int minutes = DEFAULT_MINUTES;
        Matcher m = WITH_MINUTES.matcher(text);
        if (m.matches()) {
            task = m.group(1);
            minutes = Integer.parseInt(m.group(2));
            if (minutes < 1 || minutes > MAX_MINUTES) {
                throw new BadRequestException("A session can be 1 to " + MAX_MINUTES + " minutes. If the number is part of "
                        + "the name, put the minutes after it, like: /start " + text + " " + DEFAULT_MINUTES);
            }
        }
        Matcher number = NUMBER.matcher(task);
        if (number.matches()) {
            int n = Integer.parseInt(number.group(1));
            if (n < 1 || n > open.size()) {
                throw new BadRequestException("There's no open task " + n + " today. Send /today to see the numbers.");
            }
            return new StartRequest(open.get(n - 1), null, minutes);
        }
        return named(task, minutes, open);
    }

    private static StartRequest named(String name, int minutes, List<TaskResponse> open) {
        String wanted = name.toLowerCase(Locale.ROOT);
        List<TaskResponse> exact = open.stream().filter(t -> t.title().toLowerCase(Locale.ROOT).equals(wanted)).toList();
        if (!exact.isEmpty()) {
            return new StartRequest(exact.getFirst(), null, minutes);
        }
        List<TaskResponse> partly = open.stream().filter(t -> t.title().toLowerCase(Locale.ROOT).contains(wanted)).toList();
        if (partly.size() == 1) {
            return new StartRequest(partly.getFirst(), null, minutes);
        }
        if (partly.size() > 1) {
            StringBuilder which = new StringBuilder("Which one? Send its number:");
            partly.forEach(t -> which.append("\n/start ").append(open.indexOf(t) + 1).append(' ').append(minutes)
                    .append("  (").append(Messages.shorten(t.title())).append(')'));
            throw new BadRequestException(which.toString());
        }
        if (name.length() > MAX_TITLE) {
            throw new BadRequestException("That name is too long. Keep it under " + MAX_TITLE + " characters.");
        }
        return new StartRequest(null, name, minutes);
    }
}
