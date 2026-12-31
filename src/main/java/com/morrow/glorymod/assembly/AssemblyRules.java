package com.morrow.glorymod.assembly;

import com.morrow.glorymod.part.ConnectivityValidator;
import com.morrow.glorymod.part.OverlapValidator;
import com.morrow.glorymod.part.PartState;
import java.util.ArrayList;
import java.util.List;

/**
 * 组装前置校验（服务端）：必需槽位 / 连接图 / 重叠阈值。
 * 任何一项失败都不能进入锻造试炼，也就不可成型。
 */
public final class AssemblyRules {

    public enum Error {
        NO_PARTS,
        REQUIRED_SLOT_MISSING,
        DISCONNECTED,
        FLOATING,
        OVERLAP_TOO_HIGH,
        MISSING_MATERIAL
    }

    public record Validation(boolean ok, List<Error> errors) {
    }

    private AssemblyRules() {
    }

    public static Validation validate(List<PartState> parts, List<String> requiredSlots,
                                      double overlapThreshold) {
        return validate(parts, requiredSlots, overlapThreshold, 0.05d);
    }

    public static Validation validate(List<PartState> parts, List<String> requiredSlots,
                                      double overlapThreshold, double floatingTolerance) {
        List<Error> errors = new ArrayList<>();
        if (parts == null || parts.isEmpty()) {
            errors.add(Error.NO_PARTS);
            return new Validation(false, List.copyOf(errors));
        }
        for (String slot : requiredSlots) {
            boolean present = parts.stream().anyMatch(p -> slot.equals(p.slot()));
            if (!present) {
                errors.add(Error.REQUIRED_SLOT_MISSING);
                break;
            }
        }
        if (!ConnectivityValidator.isConnected(parts)) {
            errors.add(Error.DISCONNECTED);
        }
        if (!com.morrow.glorymod.form.FloatingCheck.physicalFloatingPartIds(parts, floatingTolerance).isEmpty()) {
            errors.add(Error.FLOATING);
        }
        if (OverlapValidator.findTooMuchOverlap(parts, overlapThreshold) != null) {
            errors.add(Error.OVERLAP_TOO_HIGH);
        }
        // 部件至少要填入一种材料才能成型（不做损耗百分比/上限判定：部分填充按实际材料体积结算属性）
        for (PartState part : parts) {
            if (part.filledMb() <= 0) {
                errors.add(Error.MISSING_MATERIAL);
                break;
            }
        }
        return new Validation(errors.isEmpty(), List.copyOf(errors));
    }
}
