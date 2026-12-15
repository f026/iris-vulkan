package net.irisshaders.iris.targets;

import java.util.Set;

/** CPU-only regression checks. Run with :common:checkRenderTargetRouting. */
public final class RenderTargetRoutingTest {
	public static void main(String[] args) {
		BufferFlipper flipper = new BufferFlipper();
		var initial = flipper.snapshot();
		check(initial.isEmpty());
		for (int frame = 0; frame < 1000; frame++) {
			boolean readAlt = frame % 2 == 1;
			check(flipper.isFlipped(0) == readAlt);
			var writesMain = flipper.snapshot();
			check(RenderTargets.writesAlt(writesMain, 0) != readAlt);
			check(RenderTargets.writesAlt(writesMain, 3));
			flipper.flip(0);
			check(flipper.isFlipped(0) != readAlt);
			check(writesMain.contains(0) == readAlt);
		}
		check(initial.isEmpty() && flipper.snapshot().isEmpty());
		flipper.flip(3);
		check(flipper.snapshot().equals(Set.of(3)));
		check(!flipper.isFlipped(0));
		System.out.println("Render target routing OK");
	}

	private static void check(boolean condition) {
		if (!condition) throw new AssertionError("Invalid ping-pong routing");
	}
}
