package dev.aegisps.util;

/** Safe placeholder expansion for operator-configured punish commands. */
public final class PunishCommands {
    private PunishCommands() {
    }

    /**
     * Expands only server-controlled values. No player-supplied detail or chat
     * text is substituted, so a configured command cannot be injected through
     * packet content. A leading slash is removed before console dispatch.
     */
    public static String expand(String template, String playerName, String check) {
        if (template == null || template.isBlank()) {
            return "";
        }
        String command = template.trim();
        if (command.startsWith("/")) {
            command = command.substring(1);
        }
        String safePlayer = playerName == null ? "unknown" : playerName;
        String safeCheck = check == null ? "unknown" : check;
        StringBuilder expanded = new StringBuilder(command.length() + 32);
        int index = 0;
        while (index < command.length()) {
            if (command.startsWith("%player%", index)) {
                expanded.append(safePlayer);
                index += 8;
            } else if (command.startsWith("%check%", index)) {
                expanded.append(safeCheck);
                index += 7;
            } else {
                expanded.append(command.charAt(index++));
            }
        }
        return expanded.toString().trim();
    }
}
