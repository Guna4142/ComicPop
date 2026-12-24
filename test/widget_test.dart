import 'dart:typed_data';

import 'package:comicpop/core.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:image/image.dart' as img;

void main() {
  test('puzzle file opens only with the right password', () async {
    final jpeg = img.encodeJpg(img.Image(width: side, height: side));
    final puzzle = Puzzle(4, 'Happy birthday 🎂', jpeg);
    for (final password in ['', 'secret']) {
      final data = await packPuzzle((puzzle, password));
      expect(needsPassword(data), password.isNotEmpty);
      final opened = await unpackPuzzle((data, password));
      expect(opened.size, 4);
      expect(opened.message, puzzle.message);
      expect(opened.jpeg, puzzle.jpeg);
    }
    final locked = await packPuzzle((puzzle, 'secret'));
    await expectLater(unpackPuzzle((locked, 'wrong')), throwsA(anything));
    expect(() => needsPassword(Uint8List(100)), throwsFormatException);
  });

  test('shuffle and solved check', () {
    final order = shuffled(9);
    expect([...order]..sort(), List.generate(9, (i) => i));
    expect(isSolved([1, 0, 2], [0, 0, 2]), isTrue);
    expect(isSolved([2, 1, 0], [0, 0, 2]), isFalse);
  });

  test('comic filter keeps the picture size', () {
    expect(comicFilter(Uint8List(20 * 20 * 3), 20, 20).length, 1200);
  });
}
