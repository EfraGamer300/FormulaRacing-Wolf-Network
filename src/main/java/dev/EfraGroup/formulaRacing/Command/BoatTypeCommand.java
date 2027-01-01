package dev.EfraGroup.formulaRacing.Command;

import co.aikar.commands.BaseCommand;
import co.aikar.commands.annotation.CommandAlias;
import co.aikar.commands.annotation.Default;
import co.aikar.commands.annotation.Description;
import co.aikar.commands.annotation.Optional;
import dev.EfraGroup.formulaRacing.FormulaRacing;
import dev.EfraGroup.formulaRacing.Database.DatabaseManager;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

@CommandAlias("boattype")
@Description("Define o tipo de barco do jogador (numero). Acima de 10 usa barco customizado.")
public class BoatTypeCommand extends BaseCommand {

    private final FormulaRacing plugin;
    private final DatabaseManager databaseManager;

    public BoatTypeCommand(FormulaRacing plugin) {
        this.plugin = plugin;
        this.databaseManager = plugin.getDatabaseManager();
    }

    @Default
    public void onSet(Player player, @Optional String number) {
        if (number == null) {
            player.sendMessage(ChatColor.YELLOW + "Uso: /boattype <numero>");
            return;
        }
        int id;
        try {
            id = Integer.parseInt(number);
        } catch (NumberFormatException e) {
            player.sendMessage(ChatColor.RED + "Numero invalido.");
            return;
        }
        if (id < 1) {
            player.sendMessage(ChatColor.RED + "O numero deve ser maior que 0.");
            return;
        }
        databaseManager.setPlayerBoatType(player.getUniqueId(), id);
        if (id > 10) {
            player.sendMessage(ChatColor.GREEN + "Barco customizado definido (ID " + id + ", model data " + (id - 10) + ").");
        } else {
            player.sendMessage(ChatColor.GREEN + "Tipo de barco definido para " + id + ".");
        }
    }
}
