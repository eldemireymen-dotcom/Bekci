package tr.bekci;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

final class EylemKontrol implements Listener {
    private final Bekci b;

    EylemKontrol(Bekci b) { this.b = b; }

    private int limit(String ad, int varsayilan) {
        return b.getConfig().getInt("limitler." + ad, varsayilan);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void saldiri(PrePlayerAttackEntityEvent e) {
        Player p = e.getPlayer();
        if (b.muaf(p) || !(e.getAttacked() instanceof LivingEntity hedef)) return;
        Veri v = b.veri(p);

        int tik = Veri.say(v.vuruslar, 1000);
        if (tik > limit("saniyede-vurus", 18)) {
            b.isaretle(p, "otomatik-tik", tik + " vuruş/sn");
            v.vuruslar.clear();
        }

        // Mızraklar normalden uzağa vurur
        if (p.getInventory().getItemInMainHand().getType().name().endsWith("_SPEAR")) return;

        Location goz = p.getEyeLocation();
        BoundingBox k = hedef.getBoundingBox();
        Vector g = goz.toVector();
        Vector yakin = new Vector(
                Math.clamp(g.getX(), k.getMinX(), k.getMaxX()),
                Math.clamp(g.getY(), k.getMinY(), k.getMaxY()),
                Math.clamp(g.getZ(), k.getMinZ(), k.getMaxZ()));
        double mesafe = g.distance(yakin);

        AttributeInstance a = p.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
        double izin = (a == null ? 3 : a.getValue())
                + b.getConfig().getDouble("limitler.erisim-tolerans", 0.8)
                + Math.min(1.0, p.getPing() * 0.004);
        if (mesafe > izin) b.isaretle(p, "uzun-erisim", String.format("%.2f blok", mesafe));

        if (mesafe > 1.5) {
            Vector merkez = k.getCenter().subtract(g);
            double aci = Math.toDegrees(goz.getDirection().angle(merkez));
            if (aci > 75) b.isaretle(p, "killaura", String.format("bakmadığı yere vurdu, %.0f°", aci));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void kazmaBasla(BlockDamageEvent e) {
        Veri v = b.veri(e.getPlayer());
        float hiz = e.getBlock().getBreakSpeed(e.getPlayer()); // tick başına ilerleme
        v.kazilan = e.getBlock();
        v.kazmaBasi = System.currentTimeMillis();
        v.kazmaBeklenen = hiz > 0 && hiz < 1 ? Math.ceil(1 / hiz) * 50 : 0;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void kir(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (b.muaf(p)) return;
        Veri v = b.veri(p);
        Block blk = e.getBlock();

        if (blk.getBreakSpeed(p) < 1) { // anında kırılanlar sayılmaz
            if (blk.equals(v.kazilan) && v.kazmaBeklenen > 300) {
                long gecen = System.currentTimeMillis() - v.kazmaBasi;
                if (gecen < v.kazmaBeklenen * 0.6)
                    b.isaretle(p, "hizli-kirma", gecen + " ms (normali " + (long) v.kazmaBeklenen + " ms)");
            }
            int adet = Veri.say(v.kirmalar, 1000);
            if (adet > limit("saniyede-kirma", 12)) {
                b.isaretle(p, "nuker", adet + " blok/sn");
                v.kirmalar.clear();
            }
        }
        v.kazilan = null;
        xray(p, v, blk);
    }

    private void xray(Player p, Veri v, Block blk) {
        Material m = blk.getType();
        if (m != Material.DIAMOND_ORE && m != Material.DEEPSLATE_DIAMOND_ORE && m != Material.ANCIENT_DEBRIS)
            return;
        Location yer = blk.getLocation();
        boolean yeniDamar = v.sonMaden == null || v.sonMaden.getWorld() != yer.getWorld()
                || v.sonMaden.distanceSquared(yer) > 25;
        v.sonMaden = yer;
        if (!yeniDamar) return;
        int adet = Veri.say(v.damarlar, 600_000);
        if (adet >= limit("xray-10dk-damar", 8))
            b.isaretle(p, "xray", "10 dakikada " + adet + " değerli maden damarı, son: "
                    + yer.getBlockX() + " " + yer.getBlockY() + " " + yer.getBlockZ());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void koy(BlockPlaceEvent e) {
        Player p = e.getPlayer();
        if (b.muaf(p)) return;
        Veri v = b.veri(p);
        int adet = Veri.say(v.koymalar, 1000);
        if (adet > limit("saniyede-koyma", 14)) {
            b.isaretle(p, "hizli-koyma", adet + " blok/sn");
            v.koymalar.clear();
        }
        Block blk = e.getBlockPlaced();
        Location l = p.getLocation();
        boolean altinda = blk.getY() == l.getBlockY() - 1
                && Math.abs(blk.getX() - l.getBlockX()) <= 1
                && Math.abs(blk.getZ() - l.getBlockZ()) <= 1
                && blk.getRelative(0, -1, 0).isEmpty();
        if (altinda && l.getPitch() < 30 && !p.isSneaking() && blk.getType().isSolid())
            b.isaretle(p, "scaffold", "aşağı bakmadan altına köprü kuruyor");
    }
}
