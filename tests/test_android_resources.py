"""SDK-independent checks; these do not replace Gradle compilation/device QA."""
import re
import xml.etree.ElementTree as ET
from pathlib import Path

import javalang

ROOT = Path(__file__).resolve().parents[1] / "mobile/app/src/main"
ANDROID = "{http://schemas.android.com/apk/res/android}"


def test_java_syntax():
    for path in (ROOT / "java").rglob("*.java"):
        javalang.parse.parse(path.read_text())


def test_layouts_have_required_dimensions():
    for path in (ROOT / "res/layout").glob("*.xml"):
        for element in ET.parse(path).iter():
            assert ANDROID + "layout_width" in element.attrib, (path, element.tag)
            assert ANDROID + "layout_height" in element.attrib, (path, element.tag)


def test_string_and_id_references_resolve():
    strings = {element.attrib["name"] for element in ET.parse(ROOT / "res/values/strings.xml").getroot()}
    xml = "\n".join(p.read_text() for p in (ROOT / "res").rglob("*.xml"))
    ids = set(re.findall(r"@\+id/(\w+)", xml))
    for path in (ROOT / "java").rglob("*.java"):
        source = path.read_text()
        assert set(re.findall(r"R\.string\.(\w+)", source)) <= strings, path
        assert set(re.findall(r"R\.id\.(\w+)", source)) <= ids, path
    assert set(re.findall(r"@string/(\w+)", xml)) <= strings


def test_release_does_not_use_a_public_signing_key():
    source = (ROOT.parents[2] / "app/build.gradle").read_text()
    assert "autosub\"" not in source
    assert "../keystore/keystore.p12" not in source
    assert not (ROOT.parents[2] / "keystore/keystore.p12").exists()


def test_android_is_standalone_and_cpu_engine_is_pinned():
    main = (ROOT / "java/com/example/autosubtitle/MainActivity.java").read_text()
    assert "/api/process" not in main
    assert "serverUrl" not in main
    model = (ROOT / "java/com/example/autosubtitle/ModelFiles.java").read_text()
    assert "huggingface.co/ggerganov/whisper.cpp" in model
    assert "465707469ff3a37a2b9b8d8f89f2f99de7299dac" in model
    manifest = (ROOT / "AndroidManifest.xml").read_text()
    assert 'android:usesCleartextTraffic="false"' in manifest
    assert 'android:foregroundServiceType="dataSync"' in manifest
    cmake = (ROOT / "cpp/CMakeLists.txt").read_text()
    assert "URL_HASH SHA256=" in cmake
    assert "2eeeba56e9edd762b4b38467bab96c2517163158" in cmake
    native = (ROOT / "cpp/whisper_jni.cpp").read_text()
    assert "params.translate = false" in native
    assert "params.use_gpu = false" in native


def test_reset_is_persisted_and_does_not_delete_models():
    reset = (ROOT / 'java/com/example/autosubtitle/SessionReset.java').read_text()
    assert 'LocalJobs.get().active()' in reset
    assert 'remove("last_result")' in reset
    assert 'new File(context.getFilesDir(), "results")' in reset
    assert '"models"' not in reset
    main = (ROOT / 'java/com/example/autosubtitle/MainActivity.java').read_text()
    assert 'generation != sessionGeneration' in main
    assert 'sessionGeneration++' in main
    assert 'R.id.resetSession' in main
    style = (ROOT / 'res/values/themes.xml').read_text()
    assert '<item name="colorOnPrimary">#ffffff</item>' in style
    assert '@color/button_text' in style


def test_live_status_does_not_use_android_smart_selection():
    root = ET.parse(ROOT / 'res/layout/activity_main.xml').getroot()
    status = next(element for element in root.iter() if element.get(ANDROID + 'id') == '@+id/status')
    assert status.get(ANDROID + 'textIsSelectable') == 'false'
    assert status.get(ANDROID + 'longClickable') == 'false'
    helper = (ROOT / 'java/com/example/autosubtitle/StatusText.java').read_text()
    assert 'setTextClassifier(TextClassifier.NO_OP)' in helper
    assert 'setTextIsSelectable(false)' in helper
    assert 'ClipData.newPlainText' in helper
    main = (ROOT / 'java/com/example/autosubtitle/MainActivity.java').read_text()
    assert 'StatusText.configure(status)' in main
    assert 'StatusText.copy(this, status.getText())' in main
