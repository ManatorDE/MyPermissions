package de.manator.mypermissions.commands;

import java.util.Collection;
import java.util.List;
import java.util.function.Function;

/**
 * An argument of a command. It checks what was typed and suggests values.
 * @author ManatorDE
 * @param <T> The type of the value
 * @param label The name for the usage of the command
 * @param parser Turns the typed text into the value
 * @param suggestions Gets the arguments before this one and returns all possible values
 * @param greedy True if the argument contains everything up to the end of the line
 */
public record Argument<T>(String label, Parser<T> parser, Function<List<String>, Collection<String>> suggestions, boolean greedy) {

	/**
	 * Turns a text into a value
	 * @param <T> The type of the value
	 */
	@FunctionalInterface
	public interface Parser<T> {
		/**
		 * @param text The typed text
		 * @return The value, never null
		 * @throws CommandFailedException If the text isn't valid
		 */
		T parse(String text) throws CommandFailedException;
	}

	/**
	 * Creates an argument that is a single word
	 * @param label The name for the usage of the command
	 * @param parser Turns the typed text into the value
	 * @param suggestions Gets the arguments before this one and returns all possible values
	 */
	public Argument(String label, Parser<T> parser, Function<List<String>, Collection<String>> suggestions) {
		this(label, parser, suggestions, false);
	}
}
