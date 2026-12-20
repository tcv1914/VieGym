import 'package:flutter/material.dart';
import 'package:video_player/video_player.dart';

class CatalogAsset {
  const CatalogAsset(this.url, this.video);
  final String url;
  final bool video;

  static List<CatalogAsset> parse(Object? value) => [
    if (value is List)
      for (final item in value.whereType<Map>())
        if (item['accessUrl'] is String)
          CatalogAsset(
            item['accessUrl'] as String,
            item['mediaType'] == 'VIDEO',
          ),
  ];
}

class CatalogViewer extends StatefulWidget {
  CatalogViewer(CatalogAsset asset)
    : asset = asset,
      super(key: ValueKey(asset.url));
  final CatalogAsset asset;
  @override
  State<CatalogViewer> createState() => _CatalogViewerState();
}

class _CatalogViewerState extends State<CatalogViewer> {
  VideoPlayerController? controller;
  bool failed = false;

  Future<void> start() async {
    if (controller != null) return;
    try {
      final player = VideoPlayerController.networkUrl(
        Uri.parse(widget.asset.url),
      );
      setState(() => controller = player);
      await player.initialize();
      if (mounted) await player.play();
    } catch (_) {
      if (mounted) setState(() => failed = true);
    }
  }

  Future<void> retry() async {
    controller?.dispose();
    setState(() {
      controller = null;
      failed = false;
    });
    await start();
  }

  @override
  void dispose() {
    controller?.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    const error = Text('Không tải được nội dung. Hãy mở lại trang.');
    final videoError = Column(
      children: [
        error,
        TextButton.icon(
          key: const Key('catalog-video-retry'),
          onPressed: retry,
          icon: const Icon(Icons.refresh_rounded, size: 18),
          label: const Text('Thử lại'),
        ),
      ],
    );
    final player = controller;
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 8),
      child: !widget.asset.video
          ? Image.network(
              widget.asset.url,
              fit: BoxFit.contain,
              height: 240,
              errorBuilder: (_, _, _) => error,
            )
          : failed
          ? videoError
          : player == null
          ? OutlinedButton.icon(
              onPressed: start,
              icon: const Icon(Icons.play_circle),
              label: const Text('Xem video hướng dẫn'),
            )
          : ValueListenableBuilder<VideoPlayerValue>(
              valueListenable: player,
              builder: (context, state, child) {
                if (state.hasError) return videoError;
                if (!state.isInitialized) {
                  return const Center(child: CircularProgressIndicator());
                }
                return Column(
                  children: [
                    AspectRatio(
                      aspectRatio: state.aspectRatio,
                      child: VideoPlayer(player),
                    ),
                    Row(
                      children: [
                        IconButton(
                          tooltip: state.isPlaying ? 'Tạm dừng' : 'Phát',
                          onPressed: state.isPlaying
                              ? player.pause
                              : player.play,
                          icon: Icon(
                            state.isPlaying ? Icons.pause : Icons.play_arrow,
                          ),
                        ),
                        Expanded(
                          child: VideoProgressIndicator(
                            player,
                            allowScrubbing: true,
                          ),
                        ),
                      ],
                    ),
                  ],
                );
              },
            ),
    );
  }
}
