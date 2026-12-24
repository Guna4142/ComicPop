// Puzzle logic: comic effect, shuffle, solved check and the encrypted file.
import 'dart:convert';
import 'dart:math';
import 'dart:typed_data';

import 'package:cryptography/cryptography.dart';
import 'package:flutter/foundation.dart';
import 'package:image/image.dart' as img;

const side = 900;

/// The same picture twice: as taken and with the comic effect.
typedef Pictures = ({Uint8List original, Uint8List comic});

class Puzzle {
  Puzzle(this.size, this.message, this.jpeg);
  final int size;
  final String message;
  final Uint8List jpeg;
}

/// Decodes a photo, crops it to a square and makes the comic version.
Pictures preparePhoto(Uint8List bytes) {
  var photo = img.decodeImage(bytes);
  if (photo == null) throw const FormatException('Unknown image');
  photo = img.copyResizeCropSquare(img.bakeOrientation(photo), size: side);
  photo = photo.convert(format: img.Format.uint8, numChannels: 3);
  final rgb = photo.getBytes(order: img.ChannelOrder.rgb);
  final comic = img.Image.fromBytes(
    width: side,
    height: side,
    bytes: comicFilter(rgb, side, side).buffer,
    numChannels: 3,
  );
  return (
    original: img.encodeJpg(photo, quality: 88),
    comic: img.encodeJpg(comic, quality: 88),
  );
}

/// RGB bytes in, RGB bytes out: smooth, stepped brightness, dark outlines.
Uint8List comicFilter(Uint8List src, int w, int h) {
  final smooth = _blur(_blur(src, w, h), w, h);
  final gray = Uint8List(w * h);
  for (var i = 0; i < w * h; i++) {
    gray[i] =
        (smooth[i * 3] * 30 + smooth[i * 3 + 1] * 59 + smooth[i * 3 + 2] * 11) ~/
        100;
  }
  final out = Uint8List(w * h * 3);
  for (var y = 0; y < h; y++) {
    for (var x = 0; x < w; x++) {
      int g(int dx, int dy) =>
          gray[(y + dy).clamp(0, h - 1) * w + (x + dx).clamp(0, w - 1)];
      final gx =
          g(1, -1) + 2 * g(1, 0) + g(1, 1) - g(-1, -1) - 2 * g(-1, 0) - g(-1, 1);
      final gy =
          g(-1, 1) + 2 * g(0, 1) + g(1, 1) - g(-1, -1) - 2 * g(0, -1) - g(1, -1);
      final i = y * w + x;
      final edge = gx.abs() + gy.abs() > 110;
      final lum = gray[i];
      // Stepping only the brightness keeps the hues (a blue sky stays blue)
      final stepped = min((lum ~/ 40) * 40 + 24, 255);
      for (var c = 0; c < 3; c++) {
        out[i * 3 + c] = edge
            ? const [0x1B, 0x1B, 0x2F][c]
            : (stepped + (smooth[i * 3 + c] - lum) * 14 ~/ 10).clamp(0, 255);
      }
    }
  }
  return out;
}

Uint8List _blur(Uint8List src, int w, int h) {
  final out = Uint8List(src.length);
  for (var y = 0; y < h; y++) {
    for (var x = 0; x < w; x++) {
      for (var c = 0; c < 3; c++) {
        var sum = 0;
        for (var dy = -1; dy <= 1; dy++) {
          for (var dx = -1; dx <= 1; dx++) {
            sum +=
                src[((y + dy).clamp(0, h - 1) * w + (x + dx).clamp(0, w - 1)) *
                        3 +
                    c];
          }
        }
        out[(y * w + x) * 3 + c] = sum ~/ 9;
      }
    }
  }
  return out;
}

/// kinds[i] is equal for pieces that look identical.
List<int> pieceKinds((Uint8List, int) input) {
  final (jpeg, n) = input;
  final picture = img.decodeJpg(jpeg)!;
  final length = picture.width ~/ n;
  final pieces = List.generate(
    n * n,
    (i) => img
        .copyCrop(
          picture,
          x: (i % n) * length,
          y: (i ~/ n) * length,
          width: length,
          height: length,
        )
        .getBytes(),
  );
  return List.generate(
    n * n,
    (i) => pieces.indexWhere((p) => listEquals(p, pieces[i])),
  );
}

/// A random order in which at most one third of the pieces start in place.
List<int> shuffled(int count) {
  while (true) {
    final order = List.generate(count, (i) => i)..shuffle();
    final inPlace = List.generate(count, (i) => i).where((i) => order[i] == i);
    if (inPlace.length <= count ~/ 3) return order;
  }
}

bool isSolved(List<int> order, List<int> kinds) => List.generate(
  order.length,
  (i) => i,
).every((i) => kinds[order[i]] == kinds[i]);

// File layout: "CPOP2", password flag, salt(16), nonce(12), data, tag(16)
final _magic = ascii.encode('CPOP2');
// Stops casual peeking only. Anyone who takes the app apart can read this.
const _appKey = 'comicpop-v1-surprise';

bool needsPassword(Uint8List data) {
  if (data.length < 50 || !listEquals(data.sublist(0, 5), _magic)) {
    throw const FormatException('Not a ComicPop puzzle');
  }
  return data[5] == 1;
}

Future<SecretKey> _key(String password, List<int> salt) =>
    Pbkdf2(
      macAlgorithm: Hmac.sha256(),
      iterations: 100000,
      bits: 256,
    ).deriveKeyFromPassword(
      password: password.isEmpty ? _appKey : password,
      nonce: salt,
    );

Future<Uint8List> packPuzzle((Puzzle, String) input) async {
  final (puzzle, password) = input;
  final message = utf8.encode(puzzle.message);
  final plain = [
    puzzle.size,
    message.length >> 8,
    message.length & 255,
    ...message,
    ...puzzle.jpeg,
  ];
  final random = Random.secure();
  final salt = List.generate(16, (_) => random.nextInt(256));
  final nonce = List.generate(12, (_) => random.nextInt(256));
  final box = await AesGcm.with256bits().encrypt(
    plain,
    secretKey: await _key(password, salt),
    nonce: nonce,
  );
  return Uint8List.fromList([
    ..._magic,
    password.isEmpty ? 0 : 1,
    ...salt,
    ...nonce,
    ...box.cipherText,
    ...box.mac.bytes,
  ]);
}

/// Throws if the password is wrong or the file is damaged.
Future<Puzzle> unpackPuzzle((Uint8List, String) input) async {
  final (data, password) = input;
  final locked = needsPassword(data);
  final plain = await AesGcm.with256bits().decrypt(
    SecretBox(
      data.sublist(34, data.length - 16),
      nonce: data.sublist(22, 34),
      mac: Mac(data.sublist(data.length - 16)),
    ),
    secretKey: await _key(locked ? password : '', data.sublist(6, 22)),
  );
  final size = plain[0];
  if (size < 3 || size > 6) throw const FormatException('Bad size');
  final length = plain[1] << 8 | plain[2];
  final jpeg = Uint8List.fromList(plain.sublist(3 + length));
  final picture = img.decodeJpg(jpeg);
  if (picture == null || picture.width != side || picture.height != side) {
    throw const FormatException('Bad picture');
  }
  return Puzzle(size, utf8.decode(plain.sublist(3, 3 + length)), jpeg);
}
