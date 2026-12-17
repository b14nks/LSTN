package local.lstn;

import java.util.function.Predicate;

final class ThemePolicy {
  static final String DEVICE = "Auto";
  static final String FOLLOW = "krnl";

  static String resolve(String mode, String lastPreset, boolean dark, Predicate<String> available) {
    String requested = FOLLOW.equals(mode) ? lastPreset : mode;
    if (requested != null && !DEVICE.equals(requested) && available.test(requested)) {
      return requested;
    }
    return dark ? "Monochrome" : "Paper";
  }
}
