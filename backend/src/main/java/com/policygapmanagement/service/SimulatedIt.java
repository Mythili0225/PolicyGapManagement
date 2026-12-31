package com.policygapmanagement.service;

import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.LocalizedName;
import com.policygapmanagement.common.SimulationScenario;

/**
 * Stands in for the IT administrator of the prototype. It makes up test reports from the requested values. It
 * never contacts a device or a person.
 */
@Component
public class SimulatedIt {

	private static final LocalizedName TESTER = new LocalizedName("Ren Suzuki (simulated)", "鈴木 蓮（架空）");

	/** The other device of {@link SimulationScenario#WRONG_DEVICE}. */
	static final String OTHER_DEVICE = "PC-999";

	private final boolean enabled;

	/** A correction that was asked for. The value is the target of the confirmed requirement. */
	public record Requested(long itemId, ControlCode control, String value) {
	}

	public SimulatedIt(@Value("${policygap.simulated-it.enabled}") boolean enabled) {
		this.enabled = enabled;
	}

	/** The demo flag. Off unless the configuration turns it on. */
	public boolean isEnabled() {
		return enabled;
	}

	/** The scenarios that make sense for these controls. */
	public List<SimulationScenario> scenarios(List<ControlCode> requested) {
		if (!enabled) {
			return List.of();
		}
		return Stream.of(SimulationScenario.values())
			.filter(scenario -> scenario != SimulationScenario.LOCK_6 || requested.contains(ControlCode.LOCK))
			.toList();
	}

	/** One report for each requested correction. In {@code WRONG_DEVICE}, the first one names another device. */
	public List<TestReport> test(SimulationScenario scenario, String deviceRef, List<Requested> requested, Instant now) {
		return requested.stream().map(item -> {
			String value = observe(scenario, item);
			boolean wrongDevice = scenario == SimulationScenario.WRONG_DEVICE && item.equals(requested.getFirst());
			return new TestReport(item.itemId(), item.control(), wrongDevice ? OTHER_DEVICE : deviceRef, TESTER, now, source(item.control()),
					procedure(item.control()), value, result(item.control(), value));
		}).toList();
	}

	private static String observe(SimulationScenario scenario, Requested item) {
		return scenario == SimulationScenario.LOCK_6 && item.control() == ControlCode.LOCK
				? String.valueOf(Integer.parseInt(item.value()) + 1) : item.value();
	}

	private static LocalizedName source(ControlCode control) {
		return switch (control) {
			case USB -> new LocalizedName("Removable storage test", "端末制御テスト");
			case MAIL -> new LocalizedName("Browser upload test", "ブラウザ送信テスト");
			case LOCK -> new LocalizedName("Inactivity timer test", "画面ロック動作テスト");
			case DISK -> new LocalizedName("Encryption status check", "暗号化の状態確認");
			case FIREWALL -> new LocalizedName("Firewall status check", "ファイアウォールの状態確認");
		};
	}

	private static LocalizedName procedure(ControlCode control) {
		return switch (control) {
			case USB -> new LocalizedName("Attempted to write a dummy file to a test USB drive.",
					"検証用USBメモリへのダミーファイルの書き込みを試行。");
			case MAIL -> new LocalizedName(
					"Attached a dummy confidential file to a simulated personal webmail site in a managed browser.",
					"管理ブラウザでテスト用の機密ファイルを個人メールの模擬サイトに添付。");
			case LOCK -> new LocalizedName("Left the test laptop idle and timed the automatic lock.",
					"無操作状態で自動ロックまでの時間を測定。");
			case DISK -> new LocalizedName("Checked the system drive protection status.", "システムドライブの保護状態を確認。");
			case FIREWALL -> new LocalizedName("Inspected the active network profile.",
					"適用中のネットワークプロファイルを確認。");
		};
	}

	private static LocalizedName result(ControlCode control, String value) {
		boolean blocked = value.equals("BLOCKED");
		boolean enabled = value.equals("ENABLED");
		return switch (control) {
			case USB -> blocked ? new LocalizedName("Write denied. Zero files written.", "書き込み拒否。書き込まれたファイルは0件。")
					: new LocalizedName("Write succeeded.", "書き込み成功。");
			case MAIL -> blocked
					? new LocalizedName("Attachment blocked. Zero bytes transferred.", "添付をブロック。転送量は0バイト。")
					: new LocalizedName("The test site accepted the attachment.", "模擬サイトで添付を許可。");
			case LOCK -> {
				int seconds = Integer.parseInt(value) * 60;
				yield new LocalizedName("Time until lock: " + seconds + " seconds.", "自動ロックまでの時間: " + seconds + "秒。");
			}
			case DISK -> enabled ? new LocalizedName("Encryption is on.", "暗号化は有効。")
					: new LocalizedName("Encryption is off.", "暗号化は無効。");
			case FIREWALL -> enabled ? new LocalizedName("The firewall is on.", "ファイアウォールは有効。")
					: new LocalizedName("The firewall is off.", "ファイアウォールは無効。");
		};
	}

}
