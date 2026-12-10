package io.github.itgourmand.logicraft.engine.simulation;

import java.util.Map;

public record SimulationOptions(boolean undefinedGateInputIsError, int oscillationStepLimit) {
    public static final SimulationOptions LOGISIM_DEFAULTS = new SimulationOptions(false, 1000);

    public static SimulationOptions fromProjectOptions(Map<String, String> projectOptions) {
        boolean undefinedIsError = "error".equals(projectOptions.getOrDefault("gateUndefined", "ignore").trim());
        int limit = LOGISIM_DEFAULTS.oscillationStepLimit();
        String declaredLimit = projectOptions.get("simlimit");
        if (declaredLimit != null) {
            try {
                limit = Math.max(1, Integer.parseInt(declaredLimit.trim()));
            } catch (NumberFormatException ignored) {
                limit = LOGISIM_DEFAULTS.oscillationStepLimit();
            }
        }
        return new SimulationOptions(undefinedIsError, limit);
    }
}
