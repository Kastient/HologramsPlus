package io.github.kastient.hologramsplus.text;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import cn.nukkit.Player;
import cn.nukkit.Server;
import cn.nukkit.nbt.tag.CompoundTag;

import java.lang.reflect.Method;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolves EconomyAPI leaderboard entries and the viewer’s balance and rank.
 */
public final class PlaceholderEngine {

    private static final String PERSONAL_KEY = "player_(?:balance(?:_short)?|bal_rank)";
    private static final Pattern TOKEN_PATTERN = Pattern.compile(
            "%(bal_top_(?:name|money|short)_[1-9][0-9]*|" + PERSONAL_KEY + ")%", Pattern.CASE_INSENSITIVE);
    private static final Pattern PERSONAL = Pattern.compile("%" + PERSONAL_KEY + "%", Pattern.CASE_INSENSITIVE);
    private static final long TOP_CACHE_TTL_MS = 1000L;

    private final Server server;

    private boolean ecoChecked = false;
    private Object ecoInstance;
    private Method ecoGetAllMoney;
    private Method ecoMyMoneyPlayer;

    private record TopEntry(String name, UUID uuid, double money) {}

    // A leaderboard and the personal footer should agree on the same account snapshot.
    private boolean ranked;
    private final Map<UUID,Double> directBalances = new HashMap<>();
    private long topCacheTimestampMs = 0L;
    private List<TopEntry> topCache = List.of();
    private Map<UUID, Integer> rankByUuid = Map.of();
    private Map<String, Integer> rankByNameLower = Map.of();
    private String currencyUnit = "$";

    private final Executor worker;
    private final Map<UUID,String> names = new HashMap<>();
    private record Top(List<TopEntry> rows, Map<UUID,Integer> uuids, Map<String,Integer> names) {}
    private CompletableFuture<Top> sorting;
    private final DecimalFormat money = moneyFormat();

    public PlaceholderEngine(Server server, Executor worker) {
        this.worker = worker;
        this.server = server;
    }

    public boolean usesPlayerPlaceholders(List<String> lines) {
        return lines.stream().anyMatch(line -> PERSONAL.matcher(line).find());
    }

    public boolean hasPlaceholders(List<String> lines) {
        return lines.stream().anyMatch(line -> TOKEN_PATTERN.matcher(line).find());
    }

    public List<String> resolveAll(List<String> rawLines, Player viewer) {
        List<String> out = new ArrayList<>(rawLines.size());
        for (String line : rawLines) {
            out.add(resolve(line, viewer));
        }
        return out;
    }

    public String resolve(String raw, Player viewer) {
        if (raw == null || raw.isEmpty() || !raw.contains("%")) {
            return raw == null ? "" : raw;
        }
        Matcher m = TOKEN_PATTERN.matcher(raw);
        StringBuilder sb = new StringBuilder(raw.length() + 16);
        int lastEnd = 0;

        while (m.find()) {
            sb.append(raw, lastEnd, m.start());
            String key = m.group(1).toLowerCase(Locale.ROOT);
            String resolved = resolveToken(key, viewer);
            sb.append(resolved != null ? resolved : m.group(0));
            lastEnd = m.end();
        }
        sb.append(raw, lastEnd, raw.length());
        return sb.toString();
    }

    private String resolveToken(String key, Player viewer) {
        if (key.startsWith("bal_top_")) {
            return resolveBalanceTopToken(key);
        }

        return switch (key) {
            case "player_balance" -> formatMoneyFull(getPlayerMoney(viewer)) + getCurrencyUnit();
            case "player_balance_short" -> formatMoneyShort(getPlayerMoney(viewer)) + getCurrencyUnit();
            case "player_bal_rank" -> getPlayerBalanceRank(viewer);
            default -> null;
        };
    }

    private void ensureEconomyHook() {
        if (ecoChecked) return;
        ecoChecked = true;
        try {
            Object inst = server.getPluginManager().getPlugin("EconomyAPI");
            if (inst == null) return;
            Class<?> ecoClass = inst.getClass();
            ecoGetAllMoney = ecoClass.getMethod("getAllMoney");
            ecoMyMoneyPlayer = ecoClass.getMethod("myMoney", Player.class);
            Object unit = ecoClass.getMethod("getMonetaryUnit").invoke(inst);
            if (unit instanceof String s && !s.isEmpty()) currencyUnit = s;
            ecoInstance = inst;
        } catch (ReflectiveOperationException e) {
            server.getLogger().warning("HologramsPlus could not load EconomyAPI. " + e);
        }
    }

    // The server and the EconomyAPI provider are accessed on the server thread only.
    private void refreshBalanceTopIfNeeded() {
        ensureEconomyHook();
        if (ecoInstance == null || sorting != null) return;
        long now = System.currentTimeMillis();
        if (now - topCacheTimestampMs < TOP_CACHE_TTL_MS) return;
        topCacheTimestampMs = now;
        try {
            if (ecoGetAllMoney.invoke(ecoInstance) instanceof Map<?,?> raw) {
                var snapshot = new java.util.LinkedHashMap<>(raw);
                sorting = CompletableFuture.supplyAsync(() -> rank(snapshot),worker);
            }
        } catch (ReflectiveOperationException e) {
            server.getLogger().warning("HologramsPlus: EconomyAPI — " + e);
        }
    }

    public boolean collect() {
        directBalances.clear();
        if (sorting == null || !sorting.isDone()) return false;
        var job = sorting;
        sorting = null;
        Top result = job.join();
        boolean changed = !ranked || !topCache.equals(result.rows);
        ranked = true;
        topCache = result.rows;
        rankByUuid = result.uuids;
        rankByNameLower = result.names;
        return changed;
    }

    private static Top rank(Map<?,?> snapshot) {
        List<TopEntry> list = new ArrayList<>(snapshot.size());
        for (var entry : snapshot.entrySet()) {
            if (entry.getKey() == null || !(entry.getValue() instanceof Number num)) continue;
            String key = entry.getKey().toString().trim();
            list.add(new TopEntry(key,tryParseUuid(key),num.doubleValue()));
        }
        list.sort(Comparator.comparingDouble(TopEntry::money).reversed());
        Map<UUID,Integer> uuids = new HashMap<>();
        Map<String,Integer> names = new HashMap<>();
        for (int i = 0; i < list.size(); i++) {
            TopEntry entry = list.get(i);
            if (entry.uuid != null) uuids.putIfAbsent(entry.uuid,i+1);
            else names.putIfAbsent(entry.name.toLowerCase(Locale.ROOT),i+1);
        }
        return new Top(List.copyOf(list),uuids,names);
    }

    private String resolveBalanceTopToken(String key) {
        refreshBalanceTopIfNeeded();
        int idx;
        if (key.startsWith("bal_top_name_")) {
            idx = parsePositiveIndex(key.substring("bal_top_name_".length()));
            if (idx < 0) return null;
            if (idx >= topCache.size()) return "---";
            var row = topCache.get(idx);
            return row.uuid == null ? row.name : resolveNameFromUuid(row.uuid,row.name);
        }
        if (key.startsWith("bal_top_money_")) {
            idx = parsePositiveIndex(key.substring("bal_top_money_".length()));
            if (idx < 0) return null;
            return idx < topCache.size() ? (formatMoneyFull(topCache.get(idx).money) + currencyUnit) : ("0" + currencyUnit);
        }
        if (key.startsWith("bal_top_short_")) {
            idx = parsePositiveIndex(key.substring("bal_top_short_".length()));
            if (idx < 0) return null;
            return idx < topCache.size() ? (formatMoneyShort(topCache.get(idx).money) + currencyUnit) : ("0" + currencyUnit);
        }
        return null;
    }

    private double getPlayerMoney(Player viewer) {
        if (viewer == null) return 0.0;
        ensureEconomyHook();
        if (ranked && System.currentTimeMillis() - topCacheTimestampMs < TOP_CACHE_TTL_MS) {
            Integer rank = rankOf(viewer);
            return rank == null ? 0.0 : topCache.get(rank-1).money;
        }
        // Without a leaderboard, read only the requested account once per server tick.
        return directBalances.computeIfAbsent(viewer.getUniqueId(), id -> readAccount(viewer));
    }

    private double readAccount(Player viewer) {
        if (ecoInstance == null || ecoMyMoneyPlayer == null) return 0.0;
        try {
            Object val = ecoMyMoneyPlayer.invoke(ecoInstance, viewer);
            return val instanceof Number n ? n.doubleValue() : 0.0;
        } catch (ReflectiveOperationException ignored) {
            return 0.0;
        }
    }

    private String getCurrencyUnit() {
        ensureEconomyHook();
        return currencyUnit;
    }

    private String getPlayerBalanceRank(Player viewer) {
        if (viewer == null) return "-";
        refreshBalanceTopIfNeeded();
        Integer rank = rankOf(viewer);
        return rank != null ? String.valueOf(rank) : "-";
    }

    private Integer rankOf(Player viewer) {
        Integer r = rankByUuid.get(viewer.getUniqueId());
        if (r == null) r = rankByNameLower.get(viewer.getName().toLowerCase(Locale.ROOT));
        return r;
    }

    private String resolveNameFromUuid(UUID uuid, String fallback) {
        Optional<Player> online = server.getPlayer(uuid);
        if (online.isPresent()) {
            names.put(uuid,online.get().getName());
            return online.get().getName();
        }
        // Only look up names that actually appear on screen, once per UUID.
        return names.computeIfAbsent(uuid, key -> {
            CompoundTag tag;
            try { tag = server.getOfflinePlayerData(key,false); }
            catch (RuntimeException unavailable) { tag = null; }
            if (tag != null && !tag.getString("NameTag").isBlank()) return tag.getString("NameTag");
            return "Player_" + fallback.substring(0,6);
        });
    }

    private static UUID tryParseUuid(String s) {
        if (s.length() != 36) return null;
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static int parsePositiveIndex(String numStr) {
        try {
            int n = Integer.parseInt(numStr);
            return n >= 1 ? (n - 1) : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static DecimalFormat moneyFormat() {
        DecimalFormatSymbols sym = new DecimalFormatSymbols(Locale.US);
        sym.setGroupingSeparator(' ');
        return new DecimalFormat("#,##0", sym);
    }

    private String formatMoneyFull(double value) {
        return money.format(Math.round(value));
    }

    private String formatMoneyShort(double value) {
        double abs = Math.abs(value);
        if (abs >= 1_000_000_000.0) return String.format(Locale.US, "%.2fB", value / 1_000_000_000.0);
        if (abs >= 1_000_000.0) return String.format(Locale.US, "%.2fM", value / 1_000_000.0);
        if (abs >= 10_000.0) return String.format(Locale.US, "%.1fK", value / 1_000.0);
        return formatMoneyFull(value);
    }
}
