package dev.aegisps.gui;

import dev.aegisps.AegisPacketShieldPlugin;
import dev.aegisps.api.AegisPacketShieldApi;
import dev.aegisps.api.BlockedIp;
import dev.aegisps.api.ViolationRecord;
import dev.aegisps.util.TimeFormat;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Read-only operator GUI shared by both runtimes: recent content-free
 * violations and active IP blocks, paginated and safe to open from Folia
 * entity schedulers. No player inventory slots are touched.
 */
public final class HistoryGui implements Listener {
    private static final int INVENTORY_SIZE = 27;
    private static final int CONTENT_SLOTS = 18;
    private static final int SLOT_PREVIOUS = 18;
    private static final int SLOT_TOGGLE = 20;
    private static final int SLOT_INFO = 22;
    private static final int SLOT_REFRESH = 23;
    private static final int SLOT_NEXT = 24;
    private static final int SLOT_CLOSE = 26;
    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private final AegisPacketShieldPlugin plugin;

    public HistoryGui(AegisPacketShieldPlugin plugin) {
        this.plugin = plugin;
    }

    /** Must be called on the player's owning thread (or the main thread outside Folia). */
    public void open(Player player) {
        AegisPacketShieldApi api = plugin.api();
        if (api == null || !api.isActive()) {
            return;
        }
        GuiHolder holder = new GuiHolder();
        holder.inventory = Bukkit.createInventory(holder, INVENTORY_SIZE, "AegisPacketShield Security");
        render(holder);
        player.openInventory(holder.inventory);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof GuiHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!player.hasPermission("aegisps.command.status")) {
            player.closeInventory();
            return;
        }
        if (event.getClickedInventory() == null
                || !event.getClickedInventory().equals(event.getView().getTopInventory())) {
            return;
        }
        switch (event.getRawSlot()) {
            case SLOT_PREVIOUS -> {
                if (holder.page > 0) {
                    holder.page--;
                    render(holder);
                }
            }
            case SLOT_TOGGLE -> {
                holder.view = holder.view == View.VIOLATIONS ? View.BLOCKS : View.VIOLATIONS;
                holder.page = 0;
                render(holder);
            }
            case SLOT_REFRESH -> render(holder);
            case SLOT_NEXT -> {
                if (holder.page + 1 < holder.pages) {
                    holder.page++;
                    render(holder);
                }
            }
            case SLOT_CLOSE -> player.closeInventory();
            default -> {
                // Content and filler items are read-only.
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof GuiHolder) {
            event.setCancelled(true);
        }
    }

    private void render(GuiHolder holder) {
        AegisPacketShieldApi api = plugin.api();
        if (api == null) {
            return;
        }
        Inventory inventory = holder.inventory;
        for (int slot = 0; slot < INVENTORY_SIZE; slot++) {
            inventory.setItem(slot, filler());
        }

        List<ViolationRecord> violations = holder.view == View.VIOLATIONS
                ? api.recentViolations(Integer.MAX_VALUE) : List.of();
        List<BlockedIp> blocks = holder.view == View.BLOCKS ? api.blockedIps() : List.of();
        int total = holder.view == View.VIOLATIONS ? violations.size() : blocks.size();
        holder.pages = Math.max(1, (total + CONTENT_SLOTS - 1) / CONTENT_SLOTS);
        holder.page = Math.max(0, Math.min(holder.page, holder.pages - 1));

        int start = holder.page * CONTENT_SLOTS;
        if (holder.view == View.VIOLATIONS) {
            for (int i = 0; i < CONTENT_SLOTS && start + i < violations.size(); i++) {
                inventory.setItem(i, violationItem(violations.get(start + i)));
            }
            if (violations.isEmpty()) {
                inventory.setItem(4, item(Material.LIME_DYE, "§aNo recent violations",
                        List.of("§7Rejected packets and frames will appear here.")));
            }
        } else {
            for (int i = 0; i < CONTENT_SLOTS && start + i < blocks.size(); i++) {
                inventory.setItem(i, blockItem(blocks.get(start + i)));
            }
            if (blocks.isEmpty()) {
                inventory.setItem(4, item(Material.LIME_DYE, "§aNo active IP blocks",
                        List.of("§7Auto-blocks and /aps banip entries will appear here.")));
            }
        }

        if (holder.page > 0) {
            inventory.setItem(SLOT_PREVIOUS, item(Material.ARROW, "§aPrevious page",
                    List.of("§7Page " + holder.page + " of " + holder.pages)));
        }
        if (holder.page + 1 < holder.pages) {
            inventory.setItem(SLOT_NEXT, item(Material.ARROW, "§aNext page",
                    List.of("§7Page " + (holder.page + 2) + " of " + holder.pages)));
        }
        inventory.setItem(SLOT_TOGGLE, item(Material.COMPASS,
                holder.view == View.VIOLATIONS ? "§eShow blocked IPs" : "§eShow recent violations",
                List.of("§7Click to switch view.")));
        String viewName = holder.view == View.VIOLATIONS ? "Recent violations" : "Blocked IPs";
        inventory.setItem(SLOT_INFO, item(Material.MAP,
                "§b" + viewName + " — page " + (holder.page + 1) + "/" + holder.pages,
                List.of("§7" + total + " record" + (total == 1 ? "" : "s") + " shown.",
                        holder.view == View.VIOLATIONS ? "§7Newest first." : "§7Oldest first.")));
        inventory.setItem(SLOT_REFRESH, item(Material.EMERALD, "§aRefresh",
                List.of("§7Reload this view.")));
        inventory.setItem(SLOT_CLOSE, item(Material.BARRIER, "§cClose",
                List.of("§7Close this menu.")));
    }

    private static ItemStack violationItem(ViolationRecord record) {
        List<String> lore = new ArrayList<>();
        lore.add("§7Player: §f" + trim(record.player(), 32));
        lore.add("§7IP key: §f" + trim(record.ipGuardKey(), 48));
        lore.add("§7Detail: §f" + trim(record.detail(), 90));
        lore.add("§7Time: §f" + TIME_FORMAT.format(record.timestamp()));
        return item(Material.PAPER, "§c" + trim(record.check(), 48), lore);
    }

    private static ItemStack blockItem(BlockedIp block) {
        List<String> lore = new ArrayList<>();
        lore.add("§7Reason: §f" + trim(block.reason(), 90));
        if (block.permanent()) {
            lore.add("§7Expires: §cpermanent");
        } else {
            Duration remaining = Duration.between(Instant.now(), block.expiresAt());
            lore.add("§7Expires in: §f" + (remaining.isNegative() ? "expired"
                    : TimeFormat.humanSeconds(Math.max(1L, remaining.toSeconds()))));
        }
        lore.add("§7Created: §f" + TIME_FORMAT.format(block.createdAt()));
        return item(Material.BARRIER, "§c" + trim(block.ipGuardKey(), 48), lore);
    }

    private static ItemStack filler() {
        return item(Material.GRAY_STAINED_GLASS_PANE, "§8", List.of());
    }

    @SuppressWarnings("deprecation")
    private static ItemStack item(Material material, String name, List<String> lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static String trim(String value, int max) {
        String singleLine = value == null ? "" : value.replace('\n', ' ').replace('\r', ' ');
        return singleLine.length() <= max ? singleLine : singleLine.substring(0, max - 1) + "…";
    }

    private enum View {
        VIOLATIONS,
        BLOCKS
    }

    private static final class GuiHolder implements InventoryHolder {
        private Inventory inventory;
        private View view = View.VIOLATIONS;
        private int page;
        private int pages = 1;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
