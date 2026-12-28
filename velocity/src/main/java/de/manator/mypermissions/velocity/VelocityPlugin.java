package de.manator.mypermissions.velocity;

import java.nio.file.Path;

import org.slf4j.Logger;

import com.google.inject.Inject;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.event.ResultedEvent.ComponentResult;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.event.permission.PermissionsSetupEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;

import de.manator.mypermissions.MyPermissions;
import de.manator.mypermissions.web.WebServerHTTPD;
import net.kyori.adventure.text.Component;

/**
 * MyPermissions for the proxy Velocity. It decides about the commands and plugins of the proxy, the
 * servers behind it need MyPermissions as well.
 * @author ManatorDE
 */
public class VelocityPlugin {

	private final ProxyServer proxy;
	private final VelocityPlatform platform;
	private final MyPermissions core;
	private WebServerHTTPD webServer;

	/**
	 * The constructor of VelocityPlugin
	 * @param proxy The proxy
	 * @param logger The log of this plugin
	 * @param dataFolder The folder for the config, groups and players
	 */
	@Inject
	public VelocityPlugin(ProxyServer proxy, Logger logger, @DataDirectory Path dataFolder) {
		this.proxy = proxy;
		platform = new VelocityPlatform(this, proxy, logger, dataFolder.toFile());
		core = new MyPermissions(platform);
	}

	/**
	 * Loads everything before players can join
	 * @param e The event
	 */
	@Subscribe
	public void onStart(ProxyInitializeEvent e) {
		core.start();
		platform.start(core);
		CommandManager commands = proxy.getCommandManager();
		commands.register(commands.metaBuilder(VelocityCommand.NAME).plugin(this).build(), new VelocityCommand(core));
		if (core.getConfigFile().isWebServerEnabled()) {
			webServer = new WebServerHTTPD(core, core.getConfigFile().getWebserverPort());
		}
	}

	/**
	 * Saves what isn't saved yet
	 * @param e The event
	 */
	@Subscribe
	public void onStop(ProxyShutdownEvent e) {
		if (webServer != null) {
			webServer.stop();
		}
		platform.stop();
		core.stop();
	}

	/**
	 * Gives players their permissions before the login. It can wait for the database, so it needs its own thread.
	 * @param e The event
	 */
	@Subscribe(async = true)
	public void onPermissionsSetup(PermissionsSetupEvent e) {
		if (e.getSubject() instanceof Player player && core.isReady()
				&& core.getPlayerHandler().prepare(player.getUniqueId(), player.getUsername())) {
			PlayerPermissions permissions = platform.addPlayer(player, e.createFunction(player));
			e.setProvider(subject -> permissions);
		}
	}

	/**
	 * Players without readable data can't join, because they would lose their permissions
	 * @param e The event
	 */
	@Subscribe
	public void onLogin(LoginEvent e) {
		if (!platform.hasPermissions(e.getPlayer())) {
			e.setResult(ComponentResult.denied(Component.text("Your permissions can't be loaded at the moment. Please try again later.")));
		}
	}

	/**
	 * Forgets players that left or couldn't join
	 * @param e The event
	 */
	@Subscribe
	public void onDisconnect(DisconnectEvent e) {
		platform.removePlayer(e.getPlayer());
	}
}
