// Run with: dart run test/queue_manager_test.dart
import '../lib/queue_manager.dart';

void check(bool ok, String name) {
  if (!ok) throw StateError('FAILED: $name');
  print('ok  $name');
}

List<QueueItem> items(String album, int n) => [
      for (var i = 0; i < n; i++)
        QueueItem(id: '$album$i', albumId: album, duration: const Duration(minutes: 3)),
    ];

List<String> ids(Iterable<QueueEntry> e) => e.map((x) => x.item.id).toList();

Future<void> main() async {
  // Independent state + switching
  final m = QueueManager();
  final a = m.add(PlaybackQueue(id: 'book', name: 'Book', kind: QueueKind.audiobook, items: items('b', 3), speed: 1.5, pitch: 0.9));
  final p = m.add(PlaybackQueue(id: 'pl', name: 'Pl', items: items('p', 4), shuffleMode: ShuffleMode.stableRandom));
  m.switchTo('book');
  a.start(1);
  m.switchTo('pl', currentPosition: const Duration(minutes: 7));
  p.start(0);
  m.next();
  m.switchTo('book');
  check(a.position == const Duration(minutes: 7), 'position kept on switch');
  check(a.current!.item.id == 'b1' && a.speed == 1.5 && a.pitch == 0.9, 'book state intact');
  check(p.shuffleMode == ShuffleMode.stableRandom && p.speed == 1.0, 'queues independent');

  // Play next ordering
  final q = PlaybackQueue(id: 'q', name: 'q', items: items('x', 4))..start();
  q.playNext(const QueueItem(id: 'n1'));
  q.playNext(const QueueItem(id: 'n2'));
  check(ids([q.next()!, q.next()!, q.next()!]).join(',') == 'n1,n2,x1', 'preserve play next order');
  q.preservePlayNextOrder = false;
  q.playNext(const QueueItem(id: 'n1'));
  q.playNext(const QueueItem(id: 'n2'));
  check(q.next()!.item.id == 'n2', 'lifo play next');

  // Shuffle
  List<String> order(ShuffleMode mode) {
    final s = PlaybackQueue(id: 'same', name: 's', items: [...items('a', 5), ...items('b', 5), ...items('c', 5)], shuffleMode: mode, seed: 42);
    return ids(s.entries);
  }
  check(order(ShuffleMode.stableRandom).join() == order(ShuffleMode.stableRandom).join(), 'stable random repeatable');
  check(order(ShuffleMode.stableRandom).join() != order(ShuffleMode.off).join(), 'shuffle differs from original');
  final ra = order(ShuffleMode.stableRandomAlbums);
  var switches = 0;
  for (var i = 1; i < ra.length; i++) {
    if (ra[i][0] != ra[i - 1][0]) switches++;
  }
  check(switches == 2 && ra.join() == order(ShuffleMode.stableRandomAlbums).join(), 'albums stay grouped');
  final sh = PlaybackQueue(id: 's', name: 's', items: items('a', 6))..start(2);
  sh.shuffleMode = ShuffleMode.on;
  check(sh.current!.item.id == 'a2' && sh.currentIndex == 0 && sh.length == 6, 'shuffle on keeps current first');
  sh.shuffleMode = ShuffleMode.off;
  check(ids(sh.entries).join(',') == 'a0,a1,a2,a3,a4,a5' && sh.currentIndex == 2, 'shuffle off restores order');

  // Repeat
  final r = PlaybackQueue(id: 'r', name: 'r', items: items('r', 2))..start();
  check(r.next()!.item.id == 'r1' && r.next() == null, 'repeat off ends');
  r.repeatMode = RepeatMode.all;
  check(r.next()!.item.id == 'r0', 'repeat all wraps');
  r.repeatMode = RepeatMode.one;
  check(r.next(auto: true)!.item.id == 'r0' && r.next()!.item.id == 'r1', 'repeat one auto only');

  // Reorder
  final d = PlaybackQueue(id: 'd', name: 'd', items: items('d', 4))..start(0);
  d.reorder(0, 3);
  check(ids(d.entries).join(',') == 'd1,d2,d0,d3' && d.current!.item.id == 'd0' && d.currentIndex == 2, 'reorder keeps current');
  check(d.next()!.item.id == 'd3', 'next after reorder');

  // Previous
  d.position = const Duration(seconds: 10);
  check(d.previous()!.item.id == 'd3' && d.position == Duration.zero, 'previous restarts after threshold');
  check(d.previous()!.item.id == 'd0', 'previous goes back');

  // Crossfade
  final cm = QueueManager(crossfade: const Duration(seconds: 6));
  cm.add(PlaybackQueue(id: 'c', name: 'c', items: items('c', 2)))..start();
  final plan = cm.planCrossfade(const Duration(minutes: 3))!;
  check(plan.next.item.id == 'c1' && plan.startsAt == const Duration(minutes: 2, seconds: 54), 'crossfade plan');
  check(cm.shouldStartCrossfade(plan, const Duration(minutes: 2, seconds: 55)), 'crossfade starts');
  final g = plan.gainsAt(plan.startsAt + const Duration(seconds: 3));
  check((g.outgoing * g.outgoing + g.incoming * g.incoming - 1).abs() < 1e-9, 'equal power');
  cm.active!.next();
  check(cm.planCrossfade(const Duration(minutes: 3)) == null, 'no crossfade at end');

  // Sleep timer
  var slept = 0;
  final sm = QueueManager(onSleep: () => slept++);
  sm.add(PlaybackQueue(id: 's', name: 's', items: items('s', 2)))..start();
  sm.startSleepTimer(SleepTimerOption.endOfQueue);
  check(sm.next(auto: true)!.item.id == 's1' && slept == 0, 'sleep waits for queue end');
  check(sm.next(auto: true) == null && slept == 1 && !sm.sleepTimerActive, 'sleep at end of queue');
  sm.startCustomSleepTimer(const Duration(milliseconds: 30));
  await Future<void>.delayed(const Duration(milliseconds: 80));
  check(slept == 2, 'timed sleep fires');
  sm.startSleepTimer(SleepTimerOption.minutes15);
  check(sm.sleepRemaining!.inMinutes >= 14, '15 min timer');
  await sm.dispose();
  await m.dispose();
  await cm.dispose();
}
