"""Prints ONNX model inputs/outputs and metadata keys (run in CI for verification)."""
import sys
import onnxruntime as ort

for path in sys.argv[1:]:
    s = ort.InferenceSession(path, providers=["CPUExecutionProvider"])
    print("==", path)
    for i in s.get_inputs():
        print("  in ", i.name, i.shape, i.type)
    for o in s.get_outputs():
        print("  out", o.name, o.shape, o.type)
    meta = s.get_modelmeta().custom_metadata_map
    for k, v in meta.items():
        lines = v.splitlines()
        print(f"  meta {k}: {len(lines)} lines, first={lines[:5]!r}")
