package com.morrow.glorymod.blueprint;

/** 蓝图读写/校验失败（带错误码）。 */
public class BlueprintException extends Exception {

    private final BlueprintError error;

    public BlueprintException(BlueprintError error, String message) {
        super(error + ": " + message);
        this.error = error;
    }

    public BlueprintError error() {
        return error;
    }
}
