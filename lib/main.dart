import 'dart:async';
import 'dart:io';
import 'dart:typed_data';

import 'package:file_picker/file_picker.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:image_picker/image_picker.dart';
import 'package:path_provider/path_provider.dart';
import 'package:share_plus/share_plus.dart';

import 'core.dart';

const ink = Color(0xFF1B1B2F);
const paper = Color(0xFFFFF7E8);
const red = Color(0xFFD7263D);
const yellow = Color(0xFFFFD23F);

void main() => runApp(
  MaterialApp(
    title: 'ComicPop',
    debugShowCheckedModeBanner: false,
    theme: ThemeData(
      colorScheme: ColorScheme.fromSeed(seedColor: red, surface: paper),
      scaffoldBackgroundColor: paper,
    ),
    home: const Game(),
  ),
);

enum Screen { home, style, size, play, solved }

class Game extends StatefulWidget {
  const Game({super.key});

  @override
  State<Game> createState() => _GameState();
}

class _GameState extends State<Game> {
  final message = TextEditingController();
  final password = TextEditingController();
  Screen screen = Screen.home;
  bool busy = false;
  bool fromFriend = false;
  bool useComic = true;
  bool hint = false;
  int size = 3;
  Pictures? pictures;
  List<int> order = [];
  List<int> kinds = [];
  int? selected;
  int moves = 0;
  int seconds = 0;
  Timer? timer;

  Uint8List get picture => useComic ? pictures!.comic : pictures!.original;

  @override
  void dispose() {
    timer?.cancel();
    message.dispose();
    password.dispose();
    super.dispose();
  }

  /// Runs slow work with a spinner and shows a message if it fails.
  Future<void> work(String failure, Future<void> Function() task) async {
    if (busy) return;
    setState(() => busy = true);
    try {
      await task();
    } catch (e) {
      debugPrint('$e');
      if (mounted) {
        ScaffoldMessenger.of(
          context,
        ).showSnackBar(SnackBar(content: Text(failure)));
      }
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> pick(ImageSource source) =>
      work('Could not open the photo or camera.', () async {
        final file = await ImagePicker().pickImage(
          source: source,
          maxWidth: 1800,
          maxHeight: 1800,
          imageQuality: 95,
        );
        if (file == null) return;
        final result = await compute(preparePhoto, await file.readAsBytes());
        setState(() {
          pictures = result;
          useComic = true;
          fromFriend = false;
          message.clear();
          password.clear();
          screen = Screen.style;
        });
      });

  Future<void> startPuzzle() => work('Could not start the puzzle.', prepare);

  Future<void> prepare() async {
    kinds = await compute(pieceKinds, (picture, size));
    shuffle();
    setState(() => screen = Screen.play);
  }

  void shuffle() {
    timer?.cancel();
    final watch = Stopwatch()..start();
    setState(() {
      do {
        order = shuffled(size * size);
      } while (isSolved(order, kinds) && kinds.toSet().length > 1);
      selected = null;
      moves = 0;
      seconds = 0;
      hint = false;
    });
    timer = Timer.periodic(const Duration(milliseconds: 500), (_) {
      setState(() => seconds = watch.elapsed.inSeconds);
    });
  }

  void tap(int position) {
    setState(() {
      final first = selected;
      if (first == null) {
        selected = position;
        return;
      }
      selected = null;
      if (first == position) return;
      final piece = order[first];
      order[first] = order[position];
      order[position] = piece;
      moves++;
      if (isSolved(order, kinds)) {
        timer?.cancel();
        screen = Screen.solved;
      }
    });
  }

  /// [button] is needed because iPad shows the share sheet next to it.
  Future<void> send(BuildContext button) {
    final box = button.findRenderObject() as RenderBox;
    final origin = box.localToGlobal(Offset.zero) & box.size;
    return work('Could not create the puzzle file.', () async {
      final data = await compute(packPuzzle, (
        Puzzle(size, message.text.trim(), picture),
        password.text,
      ));
      final folder = await getTemporaryDirectory();
      final file = File(
        '${folder.path}/puzzle-${DateTime.now().millisecondsSinceEpoch}.cpop',
      );
      await file.writeAsBytes(data);
      await SharePlus.instance.share(
        ShareParams(
          text: 'I made you a puzzle! Open this file with ComicPop.',
          files: [XFile(file.path, mimeType: 'application/octet-stream')],
          sharePositionOrigin: origin,
        ),
      );
    });
  }

  Future<void> importPuzzle() =>
      work('Wrong password, or not a ComicPop puzzle.', () async {
        final file = await FilePicker.pickFile();
        if (file == null) return;
        final data = await file.readAsBytes();
        if (data.length > 5 * 1024 * 1024) throw const FormatException('Big');
        var typed = '';
        if (needsPassword(data)) {
          final answer = await askPassword();
          if (answer == null) return;
          typed = answer;
        }
        final puzzle = await compute(unpackPuzzle, (data, typed));
        pictures = (original: puzzle.jpeg, comic: puzzle.jpeg);
        size = puzzle.size;
        message.text = puzzle.message;
        fromFriend = true;
        await prepare();
      });

  Future<String?> askPassword() {
    var typed = '';
    return showDialog<String>(
      context: context,
      builder: (dialog) => AlertDialog(
        title: const Text('Enter password'),
        content: TextField(
          obscureText: true,
          autofocus: true,
          onChanged: (value) => typed = value,
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialog),
            child: const Text('Cancel'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(dialog, typed),
            child: const Text('Open'),
          ),
        ],
      ),
    );
  }

  void back() {
    if (screen == Screen.size) {
      setState(() => screen = Screen.style);
    } else {
      timer?.cancel();
      setState(() => screen = Screen.home);
    }
  }

  @override
  Widget build(BuildContext context) {
    const titles = {
      Screen.home: 'ComicPop',
      Screen.style: 'Comic style',
      Screen.size: 'Piece size',
      Screen.play: 'Solve it',
      Screen.solved: 'Solved!',
    };
    return PopScope(
      canPop: screen == Screen.home,
      onPopInvokedWithResult: (popped, _) {
        if (!popped) back();
      },
      child: Scaffold(
        appBar: AppBar(
          backgroundColor: paper,
          title: Text(
            titles[screen]!,
            style: const TextStyle(fontWeight: FontWeight.w900, color: ink),
          ),
          leading: screen == Screen.home ? null : BackButton(onPressed: back),
        ),
        body: SafeArea(
          child: Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 500),
              child: ListView(
                padding: const EdgeInsets.all(24),
                children: [
                  ...switch (screen) {
                    Screen.home => home(),
                    Screen.style => style(),
                    Screen.size => sizes(),
                    Screen.play => play(),
                    Screen.solved => solved(),
                  },
                  if (busy)
                    const Center(child: CircularProgressIndicator()),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }

  Widget button(
    String text,
    VoidCallback onPressed, {
    Color color = red,
    Color textColor = Colors.white,
  }) => Padding(
    padding: const EdgeInsets.only(top: 14),
    child: FilledButton(
      onPressed: busy ? null : onPressed,
      style: FilledButton.styleFrom(
        backgroundColor: color,
        foregroundColor: textColor,
        minimumSize: const Size.fromHeight(58),
        side: const BorderSide(color: ink, width: 3),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
      ),
      child: Text(
        text,
        style: const TextStyle(fontSize: 18, fontWeight: FontWeight.bold),
      ),
    ),
  );

  Widget preview() => Container(
    decoration: BoxDecoration(border: Border.all(color: ink, width: 4)),
    child: AspectRatio(
      aspectRatio: 1,
      child: Image.memory(picture, gaplessPlayback: true),
    ),
  );

  List<Widget> home() => [
    const Text(
      'Turn your photo into a comic puzzle',
      textAlign: TextAlign.center,
      style: TextStyle(fontSize: 20),
    ),
    const SizedBox(height: 32),
    button('Upload photo', () => pick(ImageSource.gallery)),
    button(
      'Take a picture',
      () => pick(ImageSource.camera),
      color: yellow,
      textColor: ink,
    ),
    button(
      "Import friend's puzzle",
      importPuzzle,
      color: Colors.white,
      textColor: ink,
    ),
  ];

  List<Widget> style() => [
    preview(),
    const SizedBox(height: 16),
    SegmentedButton<bool>(
      segments: const [
        ButtonSegment(value: true, label: Text('Comic')),
        ButtonSegment(value: false, label: Text('Original')),
      ],
      selected: {useComic},
      onSelectionChanged: (value) => setState(() => useComic = value.first),
    ),
    const SizedBox(height: 16),
    TextField(
      controller: message,
      maxLength: 120,
      decoration: const InputDecoration(labelText: 'Secret message'),
    ),
    TextField(
      controller: password,
      obscureText: true,
      maxLength: 30,
      decoration: const InputDecoration(
        labelText: 'Password for friend (optional)',
      ),
    ),
    button('Next', () => setState(() => screen = Screen.size)),
  ];

  List<Widget> sizes() => [
    preview(),
    const SizedBox(height: 16),
    SegmentedButton<int>(
      segments: [
        for (var n = 3; n <= 6; n++)
          ButtonSegment(value: n, label: Text('$n×$n')),
      ],
      selected: {size},
      onSelectionChanged: (value) => setState(() => size = value.first),
    ),
    button('Play it myself', startPuzzle),
    Builder(
      builder: (context) => button(
        'Send to a friend',
        () => send(context),
        color: yellow,
        textColor: ink,
      ),
    ),
  ];

  Widget tile(int position) {
    final piece = order[position];
    final row = piece ~/ size;
    final column = piece % size;
    return GestureDetector(
      onTap: () => tap(position),
      child: Container(
        foregroundDecoration: BoxDecoration(
          border: Border.all(
            color: selected == position ? red : ink,
            width: selected == position ? 4 : 1,
          ),
        ),
        child: LayoutBuilder(
          builder: (context, box) {
            final full = box.maxWidth * size;
            return ClipRect(
              child: OverflowBox(
                maxWidth: full,
                maxHeight: full,
                alignment: Alignment(
                  -1 + 2 * column / (size - 1),
                  -1 + 2 * row / (size - 1),
                ),
                child: Image.memory(
                  picture,
                  width: full,
                  height: full,
                  gaplessPlayback: true,
                ),
              ),
            );
          },
        ),
      ),
    );
  }

  String get result =>
      'Time ${seconds ~/ 60}:${(seconds % 60).toString().padLeft(2, '0')}'
      '    Moves $moves';

  List<Widget> play() => [
    Text(result, textAlign: TextAlign.center),
    const SizedBox(height: 12),
    if (hint)
      preview()
    else
      GridView.count(
        crossAxisCount: size,
        shrinkWrap: true,
        physics: const NeverScrollableScrollPhysics(),
        padding: EdgeInsets.zero,
        mainAxisSpacing: 2,
        crossAxisSpacing: 2,
        children: [for (var i = 0; i < order.length; i++) tile(i)],
      ),
    const SizedBox(height: 8),
    const Text('Tap two pieces to swap them', textAlign: TextAlign.center),
    button(
      'Hint (3 seconds)',
      () {
        setState(() => hint = true);
        Future.delayed(const Duration(seconds: 3), () {
          if (mounted) setState(() => hint = false);
        });
      },
      color: yellow,
      textColor: ink,
    ),
    button('Shuffle again', shuffle, color: Colors.white, textColor: ink),
  ];

  List<Widget> solved() => [
    preview(),
    if (message.text.trim().isNotEmpty)
      Card(
        margin: const EdgeInsets.only(top: 16),
        child: Padding(
          padding: const EdgeInsets.all(16),
          child: Text(
            message.text,
            textAlign: TextAlign.center,
            style: const TextStyle(fontSize: 22, fontWeight: FontWeight.bold),
          ),
        ),
      ),
    const SizedBox(height: 12),
    Text(result, textAlign: TextAlign.center),
    if (fromFriend)
      button('Send one back', back)
    else ...[
      Builder(
        builder: (context) =>
            button('Send to a friend', () => send(context)),
      ),
      button('New puzzle', back, color: Colors.white, textColor: ink),
    ],
  ];
}
