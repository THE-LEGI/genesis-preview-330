package org.genesis.preview;

import com.chaquo.python.Python;
import org.json.JSONObject;

/**
 * Update 78: her head, the Python side. It keeps every piece of her own work as small saved steps and decides what comes next.
 * An interface of its own, so that a test can put a made-up head in its place.
 */
interface Head {
    JSONObject ask(String command, JSONObject data) throws Exception;

    /** The real one. Python must be running and her data open: the window of Gen does that itself, the background does it in SelfWork.work. */
    Head PYTHON = (command, data) -> new JSONObject(Python.getInstance().getModule("native_bridge").callAttr("dispatch", command, data.toString()).toString());
}
