import 'package:flutter_test/flutter_test.dart';

import 'package:clubnesh_app/main.dart';

void main() {
  testWidgets('start page shows the German welcome text', (tester) async {
    await tester.pumpWidget(const ClubNeshApp());
    await tester.pumpAndSettle();
    expect(find.text('Willkommen bei ClubNesh'), findsOneWidget);
  });
}
