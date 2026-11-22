/**
 * 24 Orkhon line ornaments from the attached Orkhon Lines board.
 * Inline fragments only: the demo page, remote fonts and symbol sprite are not needed.
 * The consumer supplies the shared currentColor stroke and the 120 × 160 viewBox.
 */
export const ORKHON_MOTIFS = [
  {
    number: "01", letter: "a", name: "blade",
    markup: "<path d=\"M52 24V140\"/><path d=\"M52 52L78 40M52 52L78 64M52 84L78 72M52 84L78 96M52 116L78 104M52 116L78 128\"/> <circle cx=\"52\" cy=\"140\" r=\"2.4\" fill=\"currentColor\" stroke=\"none\"/>",
  },
  {
    number: "02", letter: "e", name: "arrow",
    markup: "<path d=\"M48 32V136\"/><path d=\"M48 32L72 54M48 32L24 54\"/><path d=\"M48 100H84V116\"/> <circle cx=\"48\" cy=\"136\" r=\"2.4\" fill=\"currentColor\" stroke=\"none\"/>",
  },
  {
    number: "03", letter: "ı", name: "reed",
    markup: "<path d=\"M46 34V128M66 34V128\"/><path d=\"M46 34L66 50M46 112L66 128\"/> <circle cx=\"56\" cy=\"76\" r=\"2\" fill=\"currentColor\" stroke=\"none\"/><circle cx=\"56\" cy=\"94\" r=\"2\" fill=\"currentColor\" stroke=\"none\"/>",
  },
  {
    number: "04", letter: "i", name: "spear",
    markup: "<path d=\"M60 18V116\"/><path d=\"M60 116L44 134L60 152L76 134Z\"/><path d=\"M60 116L46 104M60 116L74 104\"/>",
  },
  {
    number: "05", letter: "o", name: "sun",
    markup: "<circle cx=\"60\" cy=\"62\" r=\"24\"/><path d=\"M60 86V140\"/><path d=\"M60 38V18M42 44L28 30M78 44L92 30\"/>",
  },
  {
    number: "06", letter: "ö", name: "moon",
    markup: "<path d=\"M78 34A38 38 0 1 0 78 110A30 30 0 1 1 78 34Z\"/> <circle cx=\"34\" cy=\"34\" r=\"2.2\" fill=\"currentColor\" stroke=\"none\"/><circle cx=\"26\" cy=\"58\" r=\"1.6\" fill=\"currentColor\" stroke=\"none\"/> <path d=\"M44 22l2 5 5 2-5 2-2 5-2-5-5-2 5-2z\" fill=\"currentColor\" stroke=\"none\"/>",
  },
  {
    number: "07", letter: "u", name: "bow",
    markup: "<path d=\"M40 34V134\"/><path d=\"M40 54Q94 80 40 106\"/><path d=\"M40 54V106\" stroke-width=\"1.3\"/> <path d=\"M24 80H96M96 80L84 72M96 80L84 88\"/>",
  },
  {
    number: "08", letter: "ü", name: "yoke",
    markup: "<path d=\"M42 40V124M78 40V124\"/><path d=\"M42 66Q60 24 78 66\"/><path d=\"M42 100H78\"/> <circle cx=\"60\" cy=\"124\" r=\"2.4\" fill=\"currentColor\" stroke=\"none\"/>",
  },
  {
    number: "09", letter: "b", name: "horse",
    markup: "<path d=\"M58 30V132\"/><path d=\"M58 32C40 32 40 60 58 60C76 60 76 32 58 32Z\"/> <path d=\"M58 132L38 150M58 132L78 150\"/><path d=\"M58 92Q82 82 88 64\"/> <circle cx=\"58\" cy=\"46\" r=\"2\" fill=\"currentColor\" stroke=\"none\"/>",
  },
  {
    number: "10", letter: "d", name: "mountain",
    markup: "<path d=\"M18 132L46 64L66 106L82 76L102 132\"/><path d=\"M14 132H106\" stroke-width=\"1.3\"/> <circle cx=\"88\" cy=\"42\" r=\"7\"/>",
  },
  {
    number: "11", letter: "g", name: "sky",
    markup: "<path d=\"M22 34H98\"/><path d=\"M36 34V64M60 34V82M84 34V54\"/> <circle cx=\"36\" cy=\"68\" r=\"2.2\" fill=\"currentColor\" stroke=\"none\"/><circle cx=\"60\" cy=\"86\" r=\"2.2\" fill=\"currentColor\" stroke=\"none\"/><circle cx=\"84\" cy=\"58\" r=\"2.2\" fill=\"currentColor\" stroke=\"none\"/> <path d=\"M30 126H90\" stroke-width=\"1.3\"/>",
  },
  {
    number: "12", letter: "l", name: "steppe",
    markup: "<path d=\"M28 142L92 22\"/><path d=\"M44 116L68 124M54 96L30 88M66 70L90 78M78 46L54 38\"/> <path d=\"M92 14L98 22L92 30L86 22Z\"/>",
  },
  {
    number: "13", letter: "n", name: "river",
    markup: "<path d=\"M44 20V58L74 78L44 98V140\"/><path d=\"M58 26V54L86 72L58 90V134\" stroke-width=\"1.3\"/> <circle cx=\"74\" cy=\"78\" r=\"2.4\" fill=\"currentColor\" stroke=\"none\"/>",
  },
  {
    number: "14", letter: "r", name: "wolf",
    markup: "<path d=\"M36 98V54L50 66L60 44L70 66L84 54V98L60 120Z\"/> <circle cx=\"49\" cy=\"78\" r=\"2.4\" fill=\"currentColor\" stroke=\"none\"/><circle cx=\"71\" cy=\"78\" r=\"2.4\" fill=\"currentColor\" stroke=\"none\"/> <path d=\"M60 98V120\" stroke-width=\"1.3\"/>",
  },
  {
    number: "15", letter: "s", name: "snow",
    markup: "<path d=\"M60 18V142\"/><path d=\"M60 50L84 38M60 50L84 62M60 82L84 70M60 82L84 94M60 114L84 102M60 114L84 126\"/> <circle cx=\"42\" cy=\"66\" r=\"2\" fill=\"currentColor\" stroke=\"none\"/><circle cx=\"42\" cy=\"98\" r=\"2\" fill=\"currentColor\" stroke=\"none\"/><circle cx=\"42\" cy=\"130\" r=\"2\" fill=\"currentColor\" stroke=\"none\"/>",
  },
  {
    number: "16", letter: "t", name: "stone",
    markup: "<path d=\"M60 24L80 46L60 68L40 46Z\"/><path d=\"M60 68V80\"/><path d=\"M60 80L74 96L60 112L46 96Z\"/> <path d=\"M60 112V132M32 132H88\"/>",
  },
  {
    number: "17", letter: "y", name: "wind",
    markup: "<path d=\"M20 52Q60 30 94 52Q106 60 96 68\"/><path d=\"M20 84Q60 62 94 84Q106 92 96 100\"/> <path d=\"M20 116Q60 94 94 116\" stroke-width=\"1.3\"/>",
  },
  {
    number: "18", letter: "k", name: "flame",
    markup: "<path d=\"M60 142V76\"/><path d=\"M60 76Q34 54 50 26Q58 40 62 18Q86 50 60 76Z\"/> <path d=\"M60 66Q50 52 56 42\" stroke-width=\"1.3\"/><path d=\"M60 104L38 92M60 104L82 92\"/>",
  },
  {
    number: "19", letter: "q", name: "eagle",
    markup: "<path d=\"M16 64Q40 28 60 58Q80 28 104 64\"/><path d=\"M60 58V128\"/><path d=\"M60 128L44 148M60 128L76 148\"/> <circle cx=\"60\" cy=\"46\" r=\"6\"/><circle cx=\"60\" cy=\"46\" r=\"1.8\" fill=\"currentColor\" stroke=\"none\"/>",
  },
  {
    number: "20", letter: "m", name: "iron",
    markup: "<path d=\"M28 56H92\"/><path d=\"M60 56V112\"/><path d=\"M36 132H84\"/><path d=\"M60 112L36 132M60 112L84 132\"/> <path d=\"M60 76L68 84L60 92L52 84Z\" stroke-width=\"1.3\"/>",
  },
  {
    number: "21", letter: "p", name: "drum",
    markup: "<circle cx=\"60\" cy=\"64\" r=\"28\"/><path d=\"M60 92V138\"/><path d=\"M32 64H20M88 64H100\"/> <path d=\"M60 138L54 146L60 154L66 146Z\"/>",
  },
  {
    number: "22", letter: "ç", name: "branch",
    markup: "<path d=\"M60 144V34\"/><path d=\"M60 116L84 98M60 88L36 70M60 60L84 42\"/> <circle cx=\"84\" cy=\"98\" r=\"2.2\" fill=\"currentColor\" stroke=\"none\"/><circle cx=\"36\" cy=\"70\" r=\"2.2\" fill=\"currentColor\" stroke=\"none\"/><circle cx=\"84\" cy=\"42\" r=\"2.2\" fill=\"currentColor\" stroke=\"none\"/> <path d=\"M60 34L50 18M60 34L70 18\"/>",
  },
  {
    number: "23", letter: "ş", name: "cloud",
    markup: "<path d=\"M26 98V78L44 78V62L76 62V74L94 74V98Z\"/> <path d=\"M40 108L36 128M60 108L56 134M80 108L76 124\" stroke-width=\"1.3\"/>",
  },
  {
    number: "24", letter: "ng", name: "horizon",
    markup: "<path d=\"M16 114H104\"/><path d=\"M36 114A24 24 0 0 1 84 114\"/><path d=\"M60 90V72M42 98L30 86M78 98L90 86\"/> <circle cx=\"46\" cy=\"134\" r=\"2\" fill=\"currentColor\" stroke=\"none\"/><circle cx=\"74\" cy=\"134\" r=\"2\" fill=\"currentColor\" stroke=\"none\"/>",
  },
];
