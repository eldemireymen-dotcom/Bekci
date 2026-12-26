package tr.bekci;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

public final class Bekci extends JavaPlugin implements Listener {

    final Map<UUID, Veri> veriler = new HashMap<>();
    private final Set<UUID> sessiz = new HashSet<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        var pm = getServer().getPluginManager();
        pm.registerEvents(this, this);
        pm.registerEvents(new HareketKontrol(this), this);
        pm.registerEvents(new EylemKontrol(this), this);

        // Her 30 saniyede ihlal puanları 1 azalır
        Bukkit.getScheduler().runTaskTimer(this, () ->
                veriler.values().forEach(v -> v.ihlal.replaceAll((k, p) -> Math.max(0, p - 1))),
                600L, 600L);
        getLogger().info("Bekçi aktif.");
    }

    Veri veri(Player p) {
        return veriler.computeIfAbsent(p.getUniqueId(), k -> new Veri());
    }

    boolean muaf(Player p) {
        return p.hasPermission("bekci.muaf")
                || p.getGameMode() == GameMode.CREATIVE
                || p.getGameMode() == GameMode.SPECTATOR;
    }

    boolean aktif(String kontrol) {
        return getConfig().getBoolean("kontroller." + kontrol + ".aktif", true);
    }

    /** İhlal kaydeder. Eşik aşıldıysa uyarır ve true döner. */
    boolean isaretle(Player p, String kontrol, String detay) {
        if (!aktif(kontrol) || muaf(p)) return false;
        Veri v = veri(p);
        int puan = v.ihlal.merge(kontrol, 1, Integer::sum);
        if (puan < getConfig().getInt("kontroller." + kontrol + ".esik", 3)) return false;

        long simdi = System.currentTimeMillis();
        long bekleme = getConfig().getLong("uyari-bekleme-saniye", 10) * 1000;
        if (simdi - v.sonUyari.getOrDefault(kontrol, 0L) >= bekleme) {
            v.sonUyari.put(kontrol, simdi);
            uyar(p.getName() + " → " + kontrol.toUpperCase(Locale.ROOT) + " şüphesi (" + detay
                    + ", puan " + puan + ", ping " + p.getPing() + ")");
        }
        return true;
    }

    private boolean kurucuMu(Player p) {
        return getConfig().getStringList("kurucular").stream()
                .anyMatch(ad -> ad.equalsIgnoreCase(p.getName()));
    }

    private boolean alici(Player p) {
        return kurucuMu(p) || (getConfig().getBoolean("yetkililere-de-gonder", true)
                && p.hasPermission("bekci.yonet"));
    }

    private void uyar(String mesaj) {
        Component c = Component.text("[Bekçi] ", NamedTextColor.RED)
                .append(Component.text(mesaj, NamedTextColor.YELLOW));
        boolean kurucuGordu = false;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!alici(p) || sessiz.contains(p.getUniqueId())) continue;
            p.sendMessage(c);
            if (kurucuMu(p)) kurucuGordu = true;
        }
        getLogger().warning(mesaj);
        String satir = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM HH:mm:ss"))
                + " " + mesaj;
        yaz("kayitlar.log", satir);
        if (!kurucuGordu) yaz("bekleyen.log", satir);
    }

    private void yaz(String dosya, String satir) {
        try {
            getDataFolder().mkdirs();
            Files.writeString(new File(getDataFolder(), dosya).toPath(), satir + System.lineSeparator(),
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            getLogger().warning("Kayıt yazılamadı: " + e.getMessage());
        }
    }

    @EventHandler
    public void giris(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        veri(p).muafBitis = System.currentTimeMillis() + 5000;
        if (!kurucuMu(p)) return;
        File f = new File(getDataFolder(), "bekleyen.log");
        if (!f.exists()) return;
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!p.isOnline() || !f.exists()) return;
            try {
                List<String> l = Files.readAllLines(f.toPath(), StandardCharsets.UTF_8);
                p.sendMessage(Component.text("[Bekçi] Siz yokken " + l.size() + " uyarı oldu. Son 10:",
                        NamedTextColor.RED));
                l.subList(Math.max(0, l.size() - 10), l.size())
                        .forEach(s -> p.sendMessage(Component.text(s, NamedTextColor.GRAY)));
                Files.delete(f.toPath());
            } catch (IOException ex) {
                getLogger().warning("Bekleyen uyarılar okunamadı: " + ex.getMessage());
            }
        }, 60L);
    }

    @EventHandler
    public void cikis(PlayerQuitEvent e) {
        veriler.remove(e.getPlayer().getUniqueId());
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        String alt = a.length > 0 ? a[0].toLowerCase(Locale.ROOT) : "";
        switch (alt) {
            case "yenile" -> {
                reloadConfig();
                s.sendMessage("Ayarlar yenilendi.");
            }
            case "uyari" -> {
                if (s instanceof Player p) {
                    boolean acildi = sessiz.remove(p.getUniqueId());
                    if (!acildi) sessiz.add(p.getUniqueId());
                    s.sendMessage(acildi ? "Uyarılar açıldı." : "Uyarılar kapatıldı.");
                }
            }
            case "durum", "sifirla" -> {
                Player h = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : null;
                if (h == null) {
                    s.sendMessage("Kullanım: /bekci " + alt + " <çevrimiçi oyuncu>");
                } else if (alt.equals("sifirla")) {
                    veri(h).ihlal.clear();
                    s.sendMessage(h.getName() + " puanları sıfırlandı.");
                } else {
                    s.sendMessage(h.getName() + " ihlal puanları: " + veri(h).ihlal);
                }
            }
            default -> s.sendMessage("/bekci durum <oyuncu> | sifirla <oyuncu> | uyari | yenile");
        }
        return true;
    }
}
