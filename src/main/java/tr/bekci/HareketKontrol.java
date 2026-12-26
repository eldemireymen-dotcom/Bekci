package tr.bekci;

import io.papermc.paper.event.entity.EntityKnockbackEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.*;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;

final class HareketKontrol implements Listener {
    private final Bekci b;

    HareketKontrol(Bekci b) { this.b = b; }

    private void muafTut(Player p, long ms) {
        Veri v = b.veri(p);
        v.muafBitis = Math.max(v.muafBitis, System.currentTimeMillis() + ms);
        v.havada = v.suUstu = 0;
        v.dusus = v.yatayToplam = 0;
        v.pencereBasi = 0;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void isinlan(PlayerTeleportEvent e) { muafTut(e.getPlayer(), 2000); }

    @EventHandler
    public void dogus(PlayerRespawnEvent e) { muafTut(e.getPlayer(), 3000); }

    @EventHandler
    public void hizlandirma(PlayerVelocityEvent e) { muafTut(e.getPlayer(), 3000); }

    @EventHandler
    public void mizrak(PlayerRiptideEvent e) { muafTut(e.getPlayer(), 4000); }

    @EventHandler
    public void savrulma(EntityKnockbackEvent e) {
        if (e.getEntity() instanceof Player p) muafTut(p, 3000);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void hasar(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL)
            b.veri(p).sonDususHasari = System.currentTimeMillis();
        else muafTut(p, 1500);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void hareket(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        Location eski = e.getFrom(), yeni = e.getTo();
        double dx = yeni.getX() - eski.getX(), dy = yeni.getY() - eski.getY(), dz = yeni.getZ() - eski.getZ();
        double yatay = Math.hypot(dx, dz);
        if (yatay == 0 && dy == 0) return; // sadece kafa çevirme

        Veri v = b.veri(p);
        long simdi = System.currentTimeMillis();
        if (b.muaf(p) || p.getAllowFlight() || p.isGliding() || p.isInsideVehicle() || p.isRiptiding()) {
            muafTut(p, 2000);
            return;
        }
        if (simdi < v.muafBitis || mizrakTutuyor(p)
                || p.getPing() > b.getConfig().getInt("en-yuksek-ping", 400)
                || Bukkit.getTPS()[0] < b.getConfig().getDouble("en-dusuk-tps", 18)) {
            v.havada = v.suUstu = 0;
            v.dusus = v.yatayToplam = 0;
            v.pencereBasi = 0;
            return;
        }

        World w = yeni.getWorld();
        Block ayak = yeni.getBlock();
        boolean yerde = destekVar(p, w);
        boolean ozel = p.isInWater() || p.isInLava() || p.isClimbing() || p.isSwimming()
                || yumusak(ayak.getType()) || yumusak(ayak.getRelative(0, 1, 0).getType())
                || yumusak(ayak.getRelative(0, -1, 0).getType());
        if (ayak.getRelative(0, -1, 0).getType().name().contains("ICE")) v.buzBitis = simdi + 2000;

        // Hız: 1 saniyelik pencerede yatay mesafe
        if (v.pencereBasi == 0) v.pencereBasi = simdi;
        v.yatayToplam += yatay;
        long sure = simdi - v.pencereBasi;
        if (sure >= 1000) {
            double hiz = v.yatayToplam / (sure / 1000.0);
            double limit = b.getConfig().getDouble("limitler.hiz-blok-saniye", 9)
                    * Math.max(1, nitelik(p, Attribute.MOVEMENT_SPEED, 0.1) / 0.13);
            if (simdi < v.buzBitis) limit *= 2;
            if (p.hasPotionEffect(PotionEffectType.DOLPHINS_GRACE)) limit *= 2;
            if (hiz > limit && b.isaretle(p, "hiz", String.format("%.1f blok/sn", hiz))) geriCek(e);
            v.pencereBasi = simdi;
            v.yatayToplam = 0;
        }

        // Suda yürüme (Jesus)
        boolean suUstunde = !yerde && !ozel && Math.abs(dy) < 0.05
                && ayak.getRelative(0, -1, 0).getType() == Material.WATER;
        v.suUstu = suUstunde ? v.suUstu + 1 : 0;
        if (v.suUstu > 15) {
            if (b.isaretle(p, "suda-yurume", "su üstünde düz ilerliyor")) geriCek(e);
            v.suUstu = 0;
        }

        // Uçma: uzun süre havada kalıp düşmemek
        boolean etkiVar = p.hasPotionEffect(PotionEffectType.LEVITATION)
                || p.hasPotionEffect(PotionEffectType.SLOW_FALLING)
                || p.hasPotionEffect(PotionEffectType.JUMP_BOOST);
        if (yerde || ozel || etkiVar || suUstunde) {
            v.havada = 0;
        } else if (++v.havada > 20 && dy > -0.1) {
            if (b.isaretle(p, "ucma", v.havada + " hareket boyunca havada")) geriCek(e);
            v.havada = 10;
        }

        // Düşme hasarı engelleme (NoFall)
        if (ozel || etkiVar) {
            v.dusus = 0;
        } else if (!yerde) {
            if (dy < 0) v.dusus -= dy;
        } else {
            double dusus = v.dusus - Math.min(0, dy);
            v.dusus = 0;
            if (dusus > nitelik(p, Attribute.SAFE_FALL_DISTANCE, 3) + 4 && !inisYumusak(ayak)) {
                Bukkit.getScheduler().runTaskLater(b, () -> {
                    if (p.isOnline() && !p.isDead() && !p.isInWater() && !p.isInvulnerable()
                            && b.veri(p).sonDususHasari < simdi - 500)
                        b.isaretle(p, "dusme-hasari", String.format("%.0f blok düştü, hasar yok", dusus));
                }, 10L);
            }
        }
    }

    private void geriCek(PlayerMoveEvent e) {
        if (b.getConfig().getBoolean("geri-cek", false)) e.setTo(e.getFrom());
    }

    private static boolean mizrakTutuyor(Player p) {
        return p.getInventory().getItemInMainHand().getType().name().endsWith("_SPEAR");
    }

    private static double nitelik(Player p, Attribute a, double varsayilan) {
        AttributeInstance i = p.getAttribute(a);
        return i == null ? varsayilan : i.getValue();
    }

    /** Oyuncunun altında blok, tekne vb. var mı? Bilerek toleranslıdır. */
    private static boolean destekVar(Player p, World w) {
        BoundingBox k = p.getBoundingBox();
        int minY = (int) Math.floor(k.getMinY() - 0.6), maxY = (int) Math.floor(k.getMinY());
        for (int x = (int) Math.floor(k.getMinX() - 0.3); x <= (int) Math.floor(k.getMaxX() + 0.3); x++)
            for (int z = (int) Math.floor(k.getMinZ() - 0.3); z <= (int) Math.floor(k.getMaxZ() + 0.3); z++)
                for (int y = minY - 1; y <= maxY; y++) {
                    Block blk = w.getBlockAt(x, y, z);
                    // y = minY-1 yalnızca çit/duvar (1.5 blok) içindir
                    if (y < minY && !Tag.FENCES.isTagged(blk.getType()) && !Tag.WALLS.isTagged(blk.getType())
                            && !Tag.FENCE_GATES.isTagged(blk.getType())) continue;
                    if (!blk.isEmpty() && !blk.isLiquid() && (!blk.isPassable() || yumusak(blk.getType())))
                        return true;
                }
        for (Entity en : p.getNearbyEntities(1, 1.5, 1))
            if (en.getBoundingBox().getMaxY() <= k.getMinY() + 0.6) return true;
        return false;
    }

    private static boolean yumusak(Material m) {
        String n = m.name();
        return n.equals("WATER") || n.equals("LAVA") || n.equals("COBWEB") || n.equals("POWDER_SNOW")
                || n.equals("SCAFFOLDING") || n.equals("LADDER") || n.contains("VINE")
                || n.equals("HONEY_BLOCK") || n.equals("SLIME_BLOCK") || n.equals("SWEET_BERRY_BUSH")
                || n.equals("BUBBLE_COLUMN") || n.endsWith("_BED");
    }

    private static boolean inisYumusak(Block ayak) {
        for (int x = -1; x <= 1; x++)
            for (int y = -1; y <= 0; y++)
                for (int z = -1; z <= 1; z++) {
                    Material m = ayak.getRelative(x, y, z).getType();
                    if (yumusak(m) || m == Material.HAY_BLOCK) return true;
                }
        return false;
    }
}
