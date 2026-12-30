package de.manator.mypermissions.mod;

import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;

import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.LoadingModList;

/**
 * Simulates the mod loader, which Minecraft asks for the list of mods and where they are
 */
final class TestFml {

	private TestFml() {
	}

	@SuppressWarnings("unchecked") // The type of the field is known
	static void start() {
		try {
			if (Stream.of(FMLLoader.class.getDeclaredFields()).anyMatch(field -> field.getName().equals("current"))) {
				((AtomicReference<FMLLoader>) open(FMLLoader.class, "current").get(null)).set(mock(FMLLoader.class, RETURNS_DEEP_STUBS));
			} else { // Before Minecraft 1.21.9
				open(LoadingModList.class, "INSTANCE").set(null, mock(LoadingModList.class));
				open(FMLLoader.class, "gameLayer").set(null, ModuleLayer.boot());
			}
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static Field open(Class<?> owner, String name) throws ReflectiveOperationException {
		Field field = owner.getDeclaredField(name);
		field.setAccessible(true);
		return field;
	}
}
