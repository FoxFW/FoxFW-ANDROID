"""Phone bridge for the fob encode/forge engine (Chaquopy). Native C decoders handle decode."""
import json


# ---- fob bridge (Kotlin FobEngine.fobInfo/forge call these) ----
import fob_engine


def fob_info(variant):
    """JSON for the fob UI: route / buttons / freq / preset for a decoded variant."""
    return json.dumps(fob_engine.fob_info(variant))


def forge(variant, serial_hex, counter, button_code, extra=None):
    """Forge a frame for (variant, serial, counter, button) -> JSON {route,sub[,protocol]} | {error}."""
    return json.dumps(fob_engine.forge(variant, serial_hex, counter, button_code, extra))


def sample_sub():
    """Raw .sub text of the bundled VAG self-test capture (for native decode)."""
    try:
        import sample_vag
        return sample_vag.SUB
    except Exception:
        return ""
