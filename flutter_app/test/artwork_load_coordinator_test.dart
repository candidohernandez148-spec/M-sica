import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:musica/src/platform/artwork_load_coordinator.dart';

void main() {
  test('coalesces concurrent requests for the same track', () async {
    var calls = 0;
    final gate = Completer<String?>();
    final loader = ArtworkLoadCoordinator((_) {
      calls++;
      return gate.future;
    });

    final first = loader.load('track-a');
    final second = loader.load('track-a');
    expect(calls, 1);
    gate.complete('/covers/a.jpg');
    expect(await first, '/covers/a.jpg');
    expect(await second, '/covers/a.jpg');
    expect(await loader.load('track-a'), '/covers/a.jpg');
    expect(calls, 1);
  });

  test('keeps native artwork loads within the concurrency bound', () async {
    var active = 0;
    var maximum = 0;
    final gates = <Completer<String?>>[];
    final loader = ArtworkLoadCoordinator((uri) async {
      active++;
      if (active > maximum) maximum = active;
      final gate = Completer<String?>();
      gates.add(gate);
      final result = await gate.future;
      active--;
      return result;
    }, maxConcurrent: 2);

    final requests = List.generate(5, (index) => loader.load('track-$index'));
    await Future<void>.delayed(Duration.zero);
    expect(maximum, 2);
    expect(loader.pendingCount, 3);

    while (gates.length < 5) {
      gates.last.complete('/covers/${gates.length - 1}.jpg');
      await Future<void>.delayed(Duration.zero);
    }
    for (var index = 0; index < gates.length; index++) {
      if (!gates[index].isCompleted) {
        gates[index].complete('/covers/$index.jpg');
      }
    }
    await Future.wait(requests);
    expect(maximum, 2);
    expect(loader.activeCount, 0);
    expect(loader.pendingCount, 0);
  });

  test('uses a bounded least-recently-used cache including misses', () async {
    var calls = 0;
    final loader = ArtworkLoadCoordinator((uri) async {
      calls++;
      return uri == 'missing' ? null : '/covers/$uri.jpg';
    }, maxCacheEntries: 2);

    await loader.load('a');
    await loader.load('b');
    await loader.load('a'); // a becomes most recently used.
    await loader.load('missing');
    expect(loader.cachedCount, 2);
    await loader.load('a');
    await loader.load('b'); // b was evicted.
    expect(calls, 4);
  });
}
