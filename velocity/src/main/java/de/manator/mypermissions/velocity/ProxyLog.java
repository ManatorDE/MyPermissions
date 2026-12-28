package de.manator.mypermissions.velocity;

import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.SimpleFormatter;

import org.slf4j.Logger;

/**
 * Sends everything that MyPermissions logs to the log of the proxy, which uses another library than Bukkit
 * @author ManatorDE
 */
class ProxyLog extends Handler {

	private final Logger logger;
	private final SimpleFormatter formatter = new SimpleFormatter();

	private ProxyLog(Logger logger) {
		this.logger = logger;
	}

	/**
	 * Connects a logger with the log of the proxy
	 * @param source The logger that MyPermissions uses
	 * @param target The log of the proxy
	 */
	static void connect(java.util.logging.Logger source, Logger target) {
		for (Handler handler : source.getHandlers()) {
			source.removeHandler(handler);
		}
		source.setUseParentHandlers(false);
		source.addHandler(new ProxyLog(target));
	}

	@Override
	public void publish(LogRecord message) {
		if (!isLoggable(message)) {
			return;
		}
		String text = formatter.formatMessage(message);
		if (message.getLevel().intValue() >= Level.SEVERE.intValue()) {
			logger.error(text, message.getThrown());
		} else if (message.getLevel().intValue() >= Level.WARNING.intValue()) {
			logger.warn(text, message.getThrown());
		} else {
			logger.info(text, message.getThrown());
		}
	}

	@Override
	public void flush() {
		// The proxy does it
	}

	@Override
	public void close() {
		// The log belongs to the proxy
	}
}
