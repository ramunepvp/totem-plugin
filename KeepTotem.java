package example.keeptotem;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * 守護のトーテム:
 * インベントリのどこかに持っていると、死亡時にキープインベントリ(経験値も)が発動し、
 * そのアイテムが1個消える。
 *
 * 見た目は「エンチャント付きの不死のトーテム」。
 * 中身は海洋の心にトーテムのモデルを被せているので、本物のトーテムとして発動することはない。
 */
public final class KeepTotem extends JavaPlugin implements Listener {

    // 中身の素材(見た目は item_model でトーテムに差し替える)
    private static final Material BASE_MATERIAL = Material.HEART_OF_THE_SEA;

    private NamespacedKey key;          // 守護のトーテムの目印
    private NamespacedKey totemRecipeKey;
    private NamespacedKey guardianRecipeKey;

    @Override
    public void onEnable() {
        key = new NamespacedKey(this, "keep_totem");
        totemRecipeKey = new NamespacedKey(this, "craftable_totem");
        guardianRecipeKey = new NamespacedKey(this, "guardian_totem");

        registerRecipes();
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        Bukkit.removeRecipe(totemRecipeKey);
        Bukkit.removeRecipe(guardianRecipeKey);
    }

    private void registerRecipes() {
        // 不死のトーテム(バニラにはレシピがないので追加)
        //  金 ダイヤ 金
        //  ダイヤ エメラルド ダイヤ
        //  金 ダイヤ 金
        ShapedRecipe totem = new ShapedRecipe(totemRecipeKey, new ItemStack(Material.TOTEM_OF_UNDYING));
        totem.shape("GDG", "DED", "GDG");
        totem.setIngredient('G', Material.GOLD_INGOT);
        totem.setIngredient('D', Material.DIAMOND);
        totem.setIngredient('E', Material.EMERALD);
        Bukkit.addRecipe(totem);

        // 守護のトーテム
        //  ネザーレンガ ネザーラック ネザーレンガ
        //  ネザーラック トーテム ネザーラック
        //  ネザーレンガ ネザーラック ネザーレンガ
        ShapedRecipe guardian = new ShapedRecipe(guardianRecipeKey, createItem(1));
        guardian.shape("BNB", "NTN", "BNB");
        guardian.setIngredient('B', Material.NETHER_BRICK);
        guardian.setIngredient('N', Material.NETHERRACK);
        guardian.setIngredient('T', Material.TOTEM_OF_UNDYING);
        Bukkit.addRecipe(guardian);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        // レシピブックに表示する
        e.getPlayer().discoverRecipes(List.of(totemRecipeKey, guardianRecipeKey));
    }

    private ItemStack createItem(int amount) {
        ItemStack item = new ItemStack(BASE_MATERIAL, amount);
        item.editMeta(meta -> {
            meta.displayName(Component.text("守護のトーテム", NamedTextColor.GOLD)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    Component.text("持っていると、死んだ時に", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("持ち物と経験値を守る(1個消費)", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false)
            ));
            // 見た目: 不死のトーテム + エンチャントの光
            meta.setItemModel(NamespacedKey.minecraft("totem_of_undying"));
            meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        });
        return item;
    }

    private boolean isTotem(ItemStack item) {
        if (item == null || item.getType() != BASE_MATERIAL || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        return meta.getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent e) {
        // すでにgamerule等でキープインベントリなら、アイテムは消費しない
        if (e.getKeepInventory()) return;

        Player p = e.getPlayer();
        PlayerInventory inv = p.getInventory();

        int slot = -1;
        for (int i = 0; i < inv.getSize(); i++) {
            if (isTotem(inv.getItem(i))) {
                slot = i;
                break;
            }
        }
        if (slot == -1) return;

        // 1個消費
        ItemStack stack = inv.getItem(slot);
        if (stack.getAmount() > 1) {
            ItemStack rest = stack.clone();
            rest.setAmount(stack.getAmount() - 1);
            inv.setItem(slot, rest);
        } else {
            inv.setItem(slot, null);
        }

        // キープインベントリ + 経験値保持
        e.setKeepInventory(true);
        e.getDrops().clear();
        e.setKeepLevel(true);
        e.setDroppedExp(0);

        p.getWorld().playSound(p.getLocation(), Sound.ITEM_TOTEM_USE, 1.0f, 1.0f);
        p.sendMessage(Component.text("守護のトーテムが発動した!持ち物を守った。", NamedTextColor.GOLD));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 || !args[0].equalsIgnoreCase("give")) {
            sender.sendMessage("使い方: /keeptotem give [プレイヤー名] [個数]");
            return true;
        }

        Player target;
        if (args.length >= 2) {
            target = getServer().getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage("プレイヤーが見つかりません。");
                return true;
            }
        } else if (sender instanceof Player p) {
            target = p;
        } else {
            sender.sendMessage("コンソールからはプレイヤー名を指定してください。");
            return true;
        }

        int amount = 1;
        if (args.length >= 3) {
            try {
                amount = Math.max(1, Math.min(64, Integer.parseInt(args[2])));
            } catch (NumberFormatException ex) {
                sender.sendMessage("個数は数字で指定してください。");
                return true;
            }
        }

        var leftover = target.getInventory().addItem(createItem(amount));
        leftover.values().forEach(i -> target.getWorld().dropItemNaturally(target.getLocation(), i));
        sender.sendMessage(target.getName() + " に守護のトーテムを " + amount + " 個渡しました。");
        return true;
    }
}
