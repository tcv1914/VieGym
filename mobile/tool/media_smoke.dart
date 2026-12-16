import 'dart:convert';
import 'dart:io';
import 'package:flutter/material.dart';
import 'package:mobile/core/ui/catalog_media.dart';
import 'package:video_player/video_player.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  final http = HttpClient();
  final root = Uri.parse('http://127.0.0.1:49731/');
  Future<void> report(String state) async {
    final req = await http.getUrl(root.resolve(state));
    await (await req.close()).drain<void>();
  }
  try {
    final response = await (await http.getUrl(root)).close();
    final files = CatalogAsset.parse(jsonDecode(await response.transform(utf8.decoder).join()));
    final key = GlobalKey();
    runApp(MaterialApp(home: Scaffold(body: ListView(key: key, children: [
      for (final file in files) CatalogViewer(file),
    ]))));
    T? find<T extends Widget>() {
      T? result;
      void visit(Element node) {
        if (node.widget is T) result = node.widget as T;
        node.visitChildren(visit);
      }
      key.currentContext?.visitChildElements(visit);
      return result;
    }
    for (var i = 0; i < 100 && find<OutlinedButton>()?.onPressed == null; i++) {
      await Future<void>.delayed(const Duration(milliseconds: 200));
    }
    final play = find<OutlinedButton>()?.onPressed;
    if (play == null) throw StateError('No play button for ${files.length} assets');
    play();
    for (var i = 0; i < 60; i++) {
      await Future<void>.delayed(const Duration(milliseconds: 300));
      final player = find<VideoPlayer>()?.controller;
      if (find<RawImage>()?.image != null && player != null &&
          player.value.position.inMilliseconds > 300) {
        await player.pause();
        await player.seekTo(const Duration(milliseconds: 100));
        await player.play();
        await Future<void>.delayed(const Duration(milliseconds: 700));
        if (player.value.position.inMilliseconds > 250) {
          await report('pass');
          return;
        }
      }
    }
    await report('timeout');
  } catch (e, stack) {
    debugPrint('Media smoke: $e\n$stack');
    await report('fail');
  }
}
