package dev.EfraGroup.formulaRacing.Command;

import co.aikar.commands.BaseCommand;
import co.aikar.commands.annotation.CommandAlias;
import co.aikar.commands.annotation.CommandPermission;
import co.aikar.commands.annotation.Default;
import co.aikar.commands.annotation.Description;
import dev.EfraGroup.formulaRacing.FormulaRacing;
import org.bukkit.Location;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

@CommandAlias("setspawn")
@Description("Define o spawn na sua posição atual (salva no config.yml).")
@CommandPermission("formularacing.admin")
public class SetSpawnCommand extends BaseCommand {

    private final FormulaRacing plugin;

    public SetSpawnCommand(FormulaRacing plugin) {
        this.plugin = plugin;
    }

    @Default
    public void onSet(Player player) {
        Location loc = player.getLocation();
        FileConfiguration config = plugin.getConfig();
        config.set("spawn.world", loc.getWorld().getName());
        config.set("spawn.x", loc.getX());
        config.set("spawn.y", loc.getY());
        config.set("spawn.z", loc.getZ());
        config.set("spawn.yaw", loc.getYaw());
        config.set("spawn.pitch", loc.getPitch());
        plugin.saveConfig();
        player.sendMessage("§aSpawn definido na sua posição atual!");
    }
}
