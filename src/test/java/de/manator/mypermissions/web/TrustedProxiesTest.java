package de.manator.mypermissions.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TrustedProxiesTest {

	private final Logger logger = Logger.getAnonymousLogger();

	@ParameterizedTest
	@CsvSource(delimiter = '|', nullValues = "-", textBlock = """
			# The sender isn't a trusted proxy, so the header can be made up
			198.51.100.7 | 1.1.1.1                      | 198.51.100.7
			198.51.100.7 | -                            | 198.51.100.7
			# One proxy
			127.0.0.1    | 1.1.1.1                      | 1.1.1.1
			127.0.0.1    | 9.9.9.9, 1.1.1.1             | 1.1.1.1
			127.0.0.1    | -                            | 127.0.0.1
			# Two proxies
			127.0.0.1    | 9.9.9.9, 1.1.1.1, 10.0.0.2   | 1.1.1.1
			127.0.0.1    | 10.0.0.2                     | 10.0.0.2
			# The port changes with every connection
			127.0.0.1    | 1.1.1.1:50123                | 1.1.1.1
			127.0.0.1    | [2001:db8::7]:50123          | 2001:db8:0:0:0:0:0:7
			2001:db8:0:0:0:0:0:1 | 2001:DB8::7          | 2001:db8:0:0:0:0:0:7
			# Not an address
			127.0.0.1    | 1.1.1.1, unknown             | 127.0.0.1
			127.0.0.1    | 1.1.1.1, 1:2:3               | 127.0.0.1
			127.0.0.1    | 1.1.1.1, 300.1.1.1           | 127.0.0.1
			""")
	void findsTheLastAddressThatIsNotAProxy(String sender, String forwarded, String client) {
		TrustedProxies proxies = new TrustedProxies("::1, 10.0.0.2,2001:db8::1", logger);

		assertEquals(client, proxies.findClient(sender, forwarded));
	}

	@Test
	void believesNobodyByDefault() {
		assertEquals("127.0.0.1", new TrustedProxies("", logger).findClient("127.0.0.1", "1.1.1.1"));
	}

	@Test
	void warnsAboutMistakesInTheSetting() {
		List<Object> ignored = new ArrayList<>();
		logger.setUseParentHandlers(false);
		logger.addHandler(new Handler() {
			@Override
			public void publish(LogRecord message) {
				ignored.add(message.getParameters()[0]);
			}

			@Override
			public void flush() {
				// Nothing to do
			}

			@Override
			public void close() {
				// Nothing to do
			}
		});

		TrustedProxies proxies = new TrustedProxies("nginx, 127.0.0.1,", logger);

		assertEquals(List.of("nginx"), ignored);
		assertEquals("1.1.1.1", proxies.findClient("127.0.0.1", "1.1.1.1"));
	}
}
