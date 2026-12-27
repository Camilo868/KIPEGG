import 'package:flutter/material.dart';

/// Tokens compartidos de marca (design/tokens.json — OUT-12 / SPEC-21).
class KipEggColors {
  KipEggColors._();

  static const brandPrimary = Color(0xFF294936);
  static const brandPrimaryStrong = Color(0xFF184830);
  static const brandPrimaryInteractive = Color(0xFF38614D);

  /// PROHIBIDO como color de texto sobre fondos claros (1.92:1 vs #FFFFFF).
  /// Usar únicamente como acento gráfico, fondo con texto oscuro o sobre #294936.
  static const brandAccent = Color(0xFFF0B020);
  static const brandAccentSoft = Color(0xFFF8E6B5);

  static const surfaceBackground = Color(0xFFF4F5ED);
  static const surfaceBackgroundMobile = Color(0xFFF8F7EF);
  static const surfaceCard = Color(0xFFFFFFFF);
  static const surfaceSubtle = Color(0xFFEDF3E9);
  static const surfaceBorder = Color(0xFFDCE4D8);

  /// Borde de campos con contraste WCAG AA >= 3:1 (3.69:1 vs blanco, 3.43:1 vs #F8F7EF).
  static const inputBorder = Color(0xFF768A7B);

  static const textPrimary = Color(0xFF24372C);
  static const textSecondary = Color(0xFF48634D);
  static const textOnBrand = Color(0xFFF2F6E9);

  static const danger = Color(0xFF8E311E);
  static const warningBg = Color(0xFFF8EFDB);
  static const warningBorder = Color(0xFFAD7D31);
  static const warningText = Color(0xFF573B14);
}

/// Convierte una fecha ISO (`YYYY-MM-DD`) a formato visible `DD/MM/AAAA`.
String formatDisplayDate(String? iso) {
  if (iso == null || iso.trim().isEmpty) return '';
  final value = iso.trim();
  final match = RegExp(r'^(\d{4})-(\d{2})-(\d{2})$').firstMatch(value);
  if (match == null) return value;
  return '${match.group(3)}/${match.group(2)}/${match.group(1)}';
}

/// Tema Material 3 compartido de KipEgg con tipografía Inter local y áreas táctiles >= 48 dp.
ThemeData kipEggTheme() {
  final scheme = ColorScheme.fromSeed(
    seedColor: KipEggColors.brandPrimaryInteractive,
    primary: KipEggColors.brandPrimaryInteractive,
    onPrimary: Colors.white,
    secondary: KipEggColors.brandPrimaryStrong,
    surface: KipEggColors.surfaceBackgroundMobile,
    onSurface: KipEggColors.textPrimary,
    error: KipEggColors.danger,
    onError: Colors.white,
  );

  final borderShape = RoundedRectangleBorder(
    borderRadius: BorderRadius.circular(10),
  );

  return ThemeData(
    useMaterial3: true,
    fontFamily: 'Inter',
    colorScheme: scheme,
    scaffoldBackgroundColor: KipEggColors.surfaceBackgroundMobile,
    appBarTheme: const AppBarTheme(
      backgroundColor: KipEggColors.surfaceBackgroundMobile,
      foregroundColor: KipEggColors.brandPrimaryStrong,
      surfaceTintColor: Colors.transparent,
      elevation: 0,
      centerTitle: false,
      titleTextStyle: TextStyle(
        fontFamily: 'Inter',
        fontSize: 19,
        fontWeight: FontWeight.w700,
        color: KipEggColors.brandPrimaryStrong,
      ),
    ),
    cardTheme: CardThemeData(
      color: KipEggColors.surfaceCard,
      elevation: 0,
      margin: const EdgeInsets.symmetric(vertical: 4),
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(13),
        side: const BorderSide(color: KipEggColors.surfaceBorder),
      ),
    ),
    inputDecorationTheme: InputDecorationTheme(
      filled: true,
      fillColor: KipEggColors.surfaceCard,
      isDense: true,
      contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 14),
      labelStyle: const TextStyle(color: KipEggColors.textSecondary),
      border: OutlineInputBorder(
        borderRadius: BorderRadius.circular(8),
        borderSide: const BorderSide(color: KipEggColors.inputBorder, width: 1.2),
      ),
      enabledBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(8),
        borderSide: const BorderSide(color: KipEggColors.inputBorder, width: 1.2),
      ),
      focusedBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(8),
        borderSide: const BorderSide(
          color: KipEggColors.brandPrimaryStrong,
          width: 2.0,
        ),
      ),
      errorBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(8),
        borderSide: const BorderSide(color: KipEggColors.danger, width: 1.4),
      ),
      focusedErrorBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(8),
        borderSide: const BorderSide(color: KipEggColors.danger, width: 2.0),
      ),
    ),
    filledButtonTheme: FilledButtonThemeData(
      style: FilledButton.styleFrom(
        minimumSize: const Size(48, 48),
        padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 12),
        shape: borderShape,
        textStyle: const TextStyle(
          fontFamily: 'Inter',
          fontSize: 15,
          fontWeight: FontWeight.w600,
        ),
      ),
    ),
    outlinedButtonTheme: OutlinedButtonThemeData(
      style: OutlinedButton.styleFrom(
        minimumSize: const Size(48, 48),
        foregroundColor: KipEggColors.brandPrimaryStrong,
        side: const BorderSide(color: KipEggColors.inputBorder),
        shape: borderShape,
      ),
    ),
    textButtonTheme: TextButtonThemeData(
      style: TextButton.styleFrom(
        minimumSize: const Size(48, 48),
        foregroundColor: KipEggColors.brandPrimaryStrong,
        shape: borderShape,
        textStyle: const TextStyle(
          fontFamily: 'Inter',
          fontSize: 14,
          fontWeight: FontWeight.w600,
        ),
      ),
    ),
    navigationBarTheme: NavigationBarThemeData(
      backgroundColor: KipEggColors.surfaceCard,
      surfaceTintColor: Colors.transparent,
      indicatorColor: KipEggColors.surfaceBorder,
      labelTextStyle: WidgetStateProperty.resolveWith((states) {
        final selected = states.contains(WidgetState.selected);
        return TextStyle(
          fontFamily: 'Inter',
          fontSize: 12,
          fontWeight: selected ? FontWeight.w700 : FontWeight.w500,
          color: selected
              ? KipEggColors.brandPrimaryStrong
              : KipEggColors.textSecondary,
        );
      }),
      iconTheme: WidgetStateProperty.resolveWith((states) {
        final selected = states.contains(WidgetState.selected);
        return IconThemeData(
          color: selected
              ? KipEggColors.brandPrimaryStrong
              : KipEggColors.textSecondary,
        );
      }),
    ),
  );
}

/// Isotipo compacto sobre contenedor claro para encabezados.
class KipEggBrandMark extends StatelessWidget {
  const KipEggBrandMark({super.key, this.size = 34});
  final double size;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: size,
      height: size,
      padding: const EdgeInsets.all(4),
      decoration: BoxDecoration(
        color: KipEggColors.surfaceBackground,
        borderRadius: BorderRadius.circular(10),
        border: Border.all(color: KipEggColors.surfaceBorder),
      ),
      child: Image.asset(
        'assets/brand/isotipo.png',
        fit: BoxFit.contain,
        excludeFromSemantics: true,
      ),
    );
  }
}
