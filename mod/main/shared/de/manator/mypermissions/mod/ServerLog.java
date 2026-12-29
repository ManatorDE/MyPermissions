package de.manator.mypermissions.mod;

import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import org.slf4j.LoggerFactory;

/**
 * Sends the messages of MyPermissions to the log of the server, because mod loaders ignore the logger of Java
 * @author ManatorDE
 */
final class ServerLog extends Handler {

	private final org.slf4j.Logger target;

	private ServerLog(org.slf4j.Logger target) {
		this.target = target;
		setFormatter(new SimpleFormatter());
	}

	/**
	 * Connects a logger with the log of the server
	 * @param logger The logger
	 */
	static void connect(Logger logger) {
		for (Handler handler : logger.getHandlers()) {
			logger.removeHandler(handler);
		}
		logger.setUseParentHandlers(false);
		logger.addHandler(new ServerLog(LoggerFactory.getLogger(logger.getName())));
	}

	@Override
	public void publish(LogRecord entry) {
		// The server doesn't show which mod wrote a message
		String message = "[" + target.getName() + "] " + getFormatter().formatMessage(entry);
		if (entry.getLevel().intValue() >= Level.SEVERE.intValue()) {
			target.error(message, entry.getThrown());
		} else if (entry.getLevel().intValue() >= Level.WARNING.intValue()) {
			target.warn(message, entry.getThrown());
		} else {
			target.info(message, entry.getThrown());
		}
	}

	@Override
	public void flush() {
		// The server does it
	}

	@Override
	public void close() {
		// The log belongs to the server
	}
}
