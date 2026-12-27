#!/usr/bin/env python3
"""Import 검사 게이트 단위 테스트 fixture 생성기 — 정상 3.0 .typen 의 ZIP 레코드 필드만 고쳐 결함 파일 8 개를 만든다.

입력(--base): 앱의 3.0 직렬화기가 쓴 정상 .typen — 항목 순서가 mimetype → … → 페이지 획 본문 · 획 LOD(페이지 하나) →
document.json → manifest.json 이고, 로컬 레코드가 중앙 디렉터리 순서대로 빈틈없이 놓이며 EOCD 주석이 없어야 한다.
기본값은 저장소에 둔 원본 core/storage/src/testFixtures/resources/typen-import/original.typen 다(획 1 개 · PNG 1 장 · 텍스트 한 문단 문서를
3.0 직렬화기로 쓴 파일 — 그 바이트가 fixture 의 기준이라 직렬화기로 다시 쓰지 않고, 형식 식별자가 바뀌면 mimetype ·
manifest.json 두 항목만 고쳐 쓴다).

출력(--out, 기본은 원본과 같은 디렉터리): original.typen(원본 사본) 와 아래 8 개. 고친 필드 밖의 바이트는 원본과 같다.
  declared-size-mismatch.typen  document.json(DEFLATED) 의 중앙 디렉터리 풀린 크기 +1
  central-only-entry.typen      manifest.json 뒤에 로컬 서명이 아닌 4 바이트(로컬 순차 해석이 거기서 끝난다)를 두고, 그 뒤에
                                hidden.bin 의 로컬 레코드를 놓은 다음 중앙 디렉터리에만 그 항목을 더한다
  overlapping-entries.typen     페이지 획 LOD 항목의 중앙 디렉터리 로컬 오프셋을 같은 페이지 획 본문 항목의 로컬 헤더로
  overlapping-entries-self-consistent.typen
                                위와 같되 그 LOD 항목의 중앙 디렉터리 CRC-32 · 압축 크기 · 풀린 크기도 가리키는 획 본문 항목의 값으로
                                — 중앙 디렉터리 선언이 중앙 해석으로 읽은 바이트와 맞고, 로컬 순차 해석이 센 LOD 바이트와만 다르다
  crc-mismatch.typen            페이지 획 본문 항목(STORED — 로컬 헤더에 CRC 가 실린다)의 중앙 디렉터리 CRC-32 만 1 비트 뒤집음
  duplicate-name.typen          페이지 획 본문 항목의 로컬 · 중앙 레코드를 같은 내용으로 바로 뒤에 한 번 더
  bomb.typen                    document.json 을 0 바이트 268,435,457 개(Import 항목 상한 256 MiB + 1 — ImportLimits.DEFAULT
                                의 사본)의 DEFLATED(압축 수준 9, 약 260 KB)로 바꾸고 manifest 의 그 체크섬을 맞춤
  invalid-utf8-name.typen       media 항목 이름의 `img-` 바로 뒤 바이트 하나를 0xFF(UTF-8 에 나올 수 없는 바이트)로 — 로컬 헤더 ·
                                중앙 디렉터리 이름을 같이 고치고, 일반 비트 플래그의 UTF-8 표시(bit 11)는 켠 채 둔다. 호스트 JDK 는
                                그 이름에서 ZipException 으로 거부하고, 기기 libcore 는 대체 문자(U+FFFD)로 풀어 받아들일 수 있다

같은 원본 · 같은 zlib 면 출력 바이트가 같다.

사용:
  python3 tools/typen_import_fixtures.py [--base <원본 .typen>] [--out <디렉터리>]

종료 코드: 0 성공 · 1 원본이 전제와 다름(파일을 쓰지 않음) · 2 인자 오류
"""

from __future__ import annotations

import argparse
import hashlib
import os
import struct
import sys
import zlib

LOC_SIG = 0x04034B50
CEN_SIG = 0x02014B50
END_SIG = 0x06054B50
LOC_HDR = 30
CEN_HDR = 46
END_HDR = 22

BOMB_SIZE = 256 * 1024 * 1024 + 1
FIXTURE_DIR = os.path.join("app", "src", "test", "resources", "typen-import")


class BaseMismatch(Exception):
    """원본이 생성기의 전제와 다름."""


def require(condition: bool, message: str) -> None:
    if not condition:
        raise BaseMismatch(message)


class Entry:
    """항목 하나 — 로컬 레코드(헤더 · 이름 · extra · 데이터 · 데이터 서술자) 바이트와 중앙 디렉터리 레코드."""

    def __init__(self, name: str, local: bytes, central: bytes):
        self.name = name
        self.local = bytes(local)
        self.central = bytes(central)


def u32(buf: bytes, offset: int) -> int:
    return struct.unpack_from("<I", buf, offset)[0]


def parse(data: bytes) -> tuple[list[Entry], list[int]]:
    """항목 열과 각 항목의 중앙 디렉터리 레코드 위치."""
    end = len(data) - END_HDR
    require(end >= 0 and u32(data, end) == END_SIG, "EOCD 가 파일 끝에 없다(주석 없는 파일만 다룬다)")
    count, cen_size, cen_off = struct.unpack_from("<HII", data, end + 10)
    require(cen_off + cen_size == end, "중앙 디렉터리가 EOCD 바로 앞에 있지 않다")
    records, offsets, positions = [], [], []
    pos = cen_off
    for _ in range(count):
        require(u32(data, pos) == CEN_SIG, f"중앙 디렉터리 서명이 아니다 (offset={pos})")
        nlen, xlen, clen = struct.unpack_from("<HHH", data, pos + 28)
        rec = data[pos:pos + CEN_HDR + nlen + xlen + clen]
        records.append((rec[CEN_HDR:CEN_HDR + nlen].decode("utf-8"), rec))
        offsets.append(u32(rec, 42))
        positions.append(pos)
        pos += len(rec)
    bounds = offsets + [cen_off]
    require(offsets[0] == 0 and bounds == sorted(bounds), "로컬 레코드가 중앙 디렉터리 순서대로 빈틈없이 놓이지 않았다")
    entries = [Entry(name, data[bounds[i]:bounds[i + 1]], rec) for i, (name, rec) in enumerate(records)]
    return entries, positions


def serialize(entries: list[Entry], gap_before: dict[str, bytes] | None = None) -> bytes:
    """[entries] 를 순서대로 놓고 중앙 디렉터리 오프셋 · EOCD 를 다시 쓴다. [gap_before] 는 이름별로 그 로컬 레코드 앞에 끼울 바이트."""
    gap_before = gap_before or {}
    out = bytearray()
    centrals = []
    for e in entries:
        out += gap_before.get(e.name, b"")
        rec = bytearray(e.central)
        struct.pack_into("<I", rec, 42, len(out))
        centrals.append(rec)
        out += e.local
    cen_off = len(out)
    for rec in centrals:
        out += rec
    out += struct.pack("<IHHHHIIH", END_SIG, 0, 0, len(entries), len(entries), len(out) - cen_off, cen_off, 0)
    return bytes(out)


def patched(data: bytes, offset: int, value: int) -> bytes:
    out = bytearray(data)
    struct.pack_into("<I", out, offset, value)
    return bytes(out)


def make_entry(template: Entry, name: str, method: int, data: bytes, crc: int, usize: int) -> Entry:
    """데이터 서술자 없는 항목 — 판 · 수정 시각은 [template] 의 중앙 레코드에서 빌린다. 이름 UTF-8 플래그(bit 11)는 앱 writer 와 같이 켠다."""
    nb = name.encode("utf-8")
    flag = 0x0800
    ver_needed = 20 if method == 8 else 10
    ver_made = struct.unpack_from("<H", template.central, 4)[0]
    mtime, mdate = struct.unpack_from("<HH", template.central, 12)
    local = struct.pack(
        "<IHHHHHIIIHH", LOC_SIG, ver_needed, flag, method, mtime, mdate, crc, len(data), usize, len(nb), 0,
    ) + nb + data
    central = struct.pack(
        "<IHHHHHHIIIHHHHHII", CEN_SIG, ver_made, ver_needed, flag, method, mtime, mdate, crc, len(data), usize,
        len(nb), 0, 0, 0, 0, 0, 0,
    ) + nb
    return Entry(name, local, central)


def deflate(data: bytes) -> bytes:
    comp = zlib.compressobj(9, zlib.DEFLATED, -15)
    return comp.compress(data) + comp.flush()


def deflate_zeros(size: int) -> tuple[bytes, int, str]:
    """0 바이트 [size] 개의 raw DEFLATE · CRC-32 · manifest 체크섬 — 풀린 내용을 메모리에 한꺼번에 두지 않는다."""
    comp = zlib.compressobj(9, zlib.DEFLATED, -15)
    crc, sha, out = 0, hashlib.sha256(), bytearray()
    chunk = bytes(1024 * 1024)
    left = size
    while left:
        piece = chunk[:min(left, len(chunk))]
        crc = zlib.crc32(piece, crc)
        sha.update(piece)
        out += comp.compress(piece)
        left -= len(piece)
    out += comp.flush()
    return bytes(out), crc, "sha256:" + sha.hexdigest()


def inflate_local(e: Entry) -> bytes:
    """DEFLATED 항목의 풀린 내용 — 압축 크기는 중앙 레코드에서 읽는다(로컬 헤더는 데이터 서술자를 쓰면 0 이다)."""
    nlen, xlen = struct.unpack_from("<HH", e.local, 26)
    start = LOC_HDR + nlen + xlen
    return zlib.decompress(e.local[start:start + u32(e.central, 20)], -15)


def invalid_utf8_name(base: bytes, entry: Entry, central_pos: int) -> bytes:
    """[entry] 이름의 `media/img-` 바로 뒤 바이트를 로컬 헤더 · 중앙 디렉터리 둘 다 0xFF 로 바꾼 파일."""
    index = len("media/img-")
    local_pos = u32(entry.central, 42)
    require(struct.unpack_from("<H", entry.central, 8)[0] & 0x0800 != 0, "media 항목에 UTF-8 이름 플래그가 없다")
    require(base[local_pos + LOC_HDR + index] == base[central_pos + CEN_HDR + index], "로컬 · 중앙 이름이 다르다")
    out = bytearray(base)
    out[local_pos + LOC_HDR + index] = 0xFF
    out[central_pos + CEN_HDR + index] = 0xFF
    return bytes(out)


def single(entries: list[Entry], suffix: str) -> Entry:
    found = [e for e in entries if e.name.startswith("pages/") and e.name.endswith(suffix)]
    require(len(found) == 1, f"pages/*{suffix} 항목이 정확히 하나가 아니다 ({[e.name for e in found]})")
    return found[0]


def build(base: bytes) -> dict[str, bytes]:
    entries, cen_pos = parse(base)
    require(serialize(entries) == base, "항목 열을 다시 놓은 바이트가 원본과 다르다")
    names = [e.name for e in entries]
    require(names[0] == "mimetype" and names[-2:] == ["document.json", "manifest.json"], f"항목 순서가 전제와 다르다 ({names})")
    doc_i, manifest_i = len(names) - 2, len(names) - 1
    doc, manifest = entries[doc_i], entries[manifest_i]
    require(struct.unpack_from("<H", doc.central, 10)[0] == 8, "document.json 이 DEFLATED 가 아니다")
    strokes, lod = single(entries, "/strokes"), single(entries, "/lod")
    require(struct.unpack_from("<H", strokes.central, 10)[0] == 0, "페이지 획 본문 항목이 STORED 가 아니다")
    position = dict(zip(names, cen_pos))
    out = {"original.typen": base}

    out["declared-size-mismatch.typen"] = patched(base, position["document.json"] + 24, u32(doc.central, 24) + 1)

    hidden_data = b"central-directory-only entry\n"
    hidden = make_entry(entries[0], "hidden.bin", 0, hidden_data, zlib.crc32(hidden_data), len(hidden_data))
    out["central-only-entry.typen"] = serialize(entries + [hidden], gap_before={"hidden.bin": b"\x00\x00\x00\x00"})

    out["overlapping-entries.typen"] = patched(base, position[lod.name] + 42, u32(strokes.central, 42))

    require(struct.unpack_from("<H", lod.central, 10)[0] == 0, "페이지 획 LOD 항목이 STORED 가 아니다")
    consistent = base
    for field in (16, 20, 24, 42):  # CRC-32 · 압축 크기 · 풀린 크기 · 로컬 헤더 오프셋
        consistent = patched(consistent, position[lod.name] + field, u32(strokes.central, field))
    out["overlapping-entries-self-consistent.typen"] = consistent

    out["crc-mismatch.typen"] = patched(base, position[strokes.name] + 16, u32(strokes.central, 16) ^ 0x1)

    i = names.index(strokes.name)
    out["duplicate-name.typen"] = serialize(entries[:i + 1] + [Entry(strokes.name, strokes.local, strokes.central)] + entries[i + 1:])

    bomb_data, bomb_crc, bomb_sha = deflate_zeros(BOMB_SIZE)
    manifest_json = inflate_local(manifest)
    old_sha = ("sha256:" + hashlib.sha256(inflate_local(doc)).hexdigest()).encode()
    require(manifest_json.count(old_sha) == 1, "manifest 에 document.json 체크섬이 정확히 한 번 있지 않다")
    new_manifest_json = manifest_json.replace(old_sha, bomb_sha.encode())
    media = [e for e in entries if e.name.startswith("media/")]
    require(len(media) == 1 and media[0].name.startswith("media/img-"), f"media/img-* 항목이 정확히 하나가 아니다 ({[e.name for e in media]})")
    out["invalid-utf8-name.typen"] = invalid_utf8_name(base, media[0], position[media[0].name])

    out["bomb.typen"] = serialize(entries[:doc_i] + [
        make_entry(doc, "document.json", 8, bomb_data, bomb_crc, BOMB_SIZE),
        make_entry(manifest, "manifest.json", 8, deflate(new_manifest_json), zlib.crc32(new_manifest_json), len(new_manifest_json)),
    ])
    return out


def main() -> int:
    repo_root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    default_dir = os.path.join(repo_root, FIXTURE_DIR)
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--base", default=os.path.join(default_dir, "original.typen"), help="원본 3.0 .typen")
    parser.add_argument("--out", default=default_dir, help="출력 디렉터리")
    args = parser.parse_args()
    with open(args.base, "rb") as f:
        base = f.read()
    try:
        outputs = build(base)
    except BaseMismatch as e:
        print(f"원본이 전제와 다르다: {e}", file=sys.stderr)
        return 1
    os.makedirs(args.out, exist_ok=True)
    for name, blob in outputs.items():
        with open(os.path.join(args.out, name), "wb") as f:
            f.write(blob)
        print(f"{name}\t{len(blob)} B\tsha256={hashlib.sha256(blob).hexdigest()}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
