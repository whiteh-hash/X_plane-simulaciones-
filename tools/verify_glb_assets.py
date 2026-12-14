#!/usr/bin/env python3
"""Strict offline validation for the pinned CC0 GLB assets shipped by Vertil Flight (X_plane)."""
import hashlib
import json
import pathlib
import struct
import sys

ROOT = pathlib.Path("app/src/main/assets/aircraft")
EXPECTED = {
    "high-wing-bush-plane.glb": "1fb22747327b36b17fd3f891c87ecdd8a4098d861b142341de61f8799765c026",
    "vintage-propeller-airliner.glb": "1508b27562255ab9821abb7b7670b2ec50d78c381b92dd508bc5048c3e2fb6f9",
    "commercial-passenger-airliner.glb": "7879df691d2288595d30cabe6e56449d31c0859ee3831d5d326d4faf8de82011",
    "regional-jet-airliner.glb": "0eb925596acb24c3bc69f737fe3b03a5ca1b365b13414122165ad4ef9c2dc80e",
    "airport-terminal.glb": "038209ebd464b709d665e76569f89035743979eea4936866eb9be7b54a24effe",
    "airport-control-tower.glb": "8264c7de19ba511a50103a883a0e47341d4d5134a4ffe5cc061cbd4ca65c8c01",
    "palm-tree.glb": "02ff8775fc742e86dc514d2331525404cd541b4cd3ce8aed443f2046da91c203",
    "airliner-cockpit.glb": "0bea44b8cb52ac2f43a23b5f241d94eca19ed3ed104c4d00511292f1600745f9",
}


def inspect(path: pathlib.Path, expected_hash: str) -> None:
    data = path.read_bytes()
    digest = hashlib.sha256(data).hexdigest()
    if digest != expected_hash:
        raise ValueError(f"{path.name}: SHA-256 mismatch ({digest})")
    if len(data) < 20:
        raise ValueError(f"{path.name}: truncated GLB")
    magic, version, declared = struct.unpack_from("<III", data, 0)
    if magic != 0x46546C67 or version != 2 or declared != len(data):
        raise ValueError(f"{path.name}: invalid GLB 2.0 header/length")
    offset, document, binary = 12, None, None
    while offset < declared:
        if offset + 8 > declared:
            raise ValueError(f"{path.name}: truncated chunk header")
        length, kind = struct.unpack_from("<II", data, offset)
        offset += 8
        end = offset + length
        if end > declared:
            raise ValueError(f"{path.name}: chunk exceeds file length")
        chunk = data[offset:end]
        offset = end
        if kind == 0x4E4F534A:
            document = json.loads(chunk.rstrip(b" \t\r\n\0").decode("utf-8"))
        elif kind == 0x004E4942:
            binary = chunk
    if document is None or binary is None:
        raise ValueError(f"{path.name}: missing JSON or BIN chunk")
    views = document.get("bufferViews", [])
    accessors = document.get("accessors", [])
    meshes = document.get("meshes", [])
    if not meshes:
        raise ValueError(f"{path.name}: no meshes")
    triangles = 0
    for mesh in meshes:
        for primitive in mesh.get("primitives", []):
            if primitive.get("mode", 4) != 4:
                raise ValueError(f"{path.name}: non-triangle primitive")
            attrs = primitive.get("attributes", {})
            if not all(k in attrs for k in ("POSITION", "NORMAL", "TEXCOORD_0")):
                raise ValueError(f"{path.name}: required vertex attributes missing")
            pos = accessors[attrs["POSITION"]]
            if pos.get("type") != "VEC3" or pos.get("componentType") != 5126:
                raise ValueError(f"{path.name}: unsupported position accessor")
            count = pos["count"]
            if "indices" in primitive:
                index = accessors[primitive["indices"]]
                if index.get("type") != "SCALAR" or index.get("componentType") not in (5121, 5123, 5125):
                    raise ValueError(f"{path.name}: invalid index accessor")
                if index["count"] % 3:
                    raise ValueError(f"{path.name}: index count is not triangles")
                view = views[index["bufferView"]]
                component_size = {5121: 1, 5123: 2, 5125: 4}[index["componentType"]]
                stride = view.get("byteStride", component_size)
                start = view.get("byteOffset", 0) + index.get("byteOffset", 0)
                for i in range(index["count"]):
                    at = start + i * stride
                    value = int.from_bytes(binary[at:at + component_size], "little")
                    if value >= count:
                        raise ValueError(f"{path.name}: index outside vertex range")
                triangles += index["count"] // 3
            else:
                if count % 3:
                    raise ValueError(f"{path.name}: unindexed vertex count is not triangles")
                triangles += count // 3
    for image in document.get("images", []):
        if "bufferView" not in image:
            raise ValueError(f"{path.name}: image is not embedded in GLB")
        view = views[image["bufferView"]]
        start, size = view.get("byteOffset", 0), view["byteLength"]
        if start < 0 or size <= 0 or start + size > len(binary):
            raise ValueError(f"{path.name}: embedded image range is invalid")
    if not document.get("images"):
        raise ValueError(f"{path.name}: no embedded textures")
    print(f"PASS {path.name}: {len(meshes)} meshes, {triangles:,} triangles, {len(document['images'])} embedded textures, sha256={digest}")


def main() -> int:
    try:
        for name, digest in EXPECTED.items():
            path = ROOT / name
            if not path.is_file():
                raise FileNotFoundError(f"Required asset missing: {path}")
            inspect(path, digest)
    except Exception as error:
        print(f"ASSET VALIDATION FAILED: {error}", file=sys.stderr)
        return 1
    print(f"All {len(EXPECTED)} pinned GLB assets passed structural and integrity validation.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
