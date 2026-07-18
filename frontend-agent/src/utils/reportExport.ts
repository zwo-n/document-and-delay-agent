import { marked } from 'marked';
import type { Tokens } from 'marked';
import {
  Document, Packer, Paragraph, TextRun, Table, TableRow, TableCell,
  HeadingLevel, WidthType, BorderStyle, AlignmentType, ShadingType,
} from 'docx';
import { jsPDF } from 'jspdf';
import { saveAs } from 'file-saver';

/**
 * 최종 보고서(markdown 텍스트)를 docx/pdf로 내보내기 위한 변환 유틸.
 * 백엔드가 report.reportContent로 markdown 문자열만 내려주기 때문에, 프론트에서
 * marked로 토큰화한 뒤 각 포맷의 네이티브 구조(docx의 Paragraph/Table, pdf의 텍스트/표)로
 * 다시 그려준다. 화면에 보이는 ReactMarkdown 렌더링과는 별도의 경로다.
 */

const HEADING_LEVEL_MAP: Record<number, (typeof HeadingLevel)[keyof typeof HeadingLevel]> = {
  1: HeadingLevel.HEADING_1,
  2: HeadingLevel.HEADING_2,
  3: HeadingLevel.HEADING_3,
  4: HeadingLevel.HEADING_4,
  5: HeadingLevel.HEADING_5,
  6: HeadingLevel.HEADING_6,
};

function inlineTokensToRuns(tokens: Tokens.Generic[] | undefined, baseBold = false): TextRun[] {
  if (!tokens || tokens.length === 0) return [];
  const runs: TextRun[] = [];
  for (const token of tokens) {
    switch (token.type) {
      case 'strong':
        runs.push(...inlineTokensToRuns((token as Tokens.Strong).tokens, true));
        break;
      case 'em':
        runs.push(new TextRun({ text: (token as Tokens.Em).text, italics: true, bold: baseBold }));
        break;
      case 'codespan':
        runs.push(new TextRun({ text: (token as Tokens.Codespan).text, font: 'Courier New', bold: baseBold }));
        break;
      case 'link':
        runs.push(new TextRun({ text: (token as Tokens.Link).text, bold: baseBold, color: '1a237e', underline: {} }));
        break;
      case 'text':
      default:
        runs.push(new TextRun({ text: (token as Tokens.Text).text ?? (token as any).raw ?? '', bold: baseBold }));
    }
  }
  return runs;
}

const CELL_BORDER = { style: BorderStyle.SINGLE, size: 1, color: 'CCCCCC' };
const TABLE_BORDERS = { top: CELL_BORDER, bottom: CELL_BORDER, left: CELL_BORDER, right: CELL_BORDER, insideHorizontal: CELL_BORDER, insideVertical: CELL_BORDER };

function markdownTableToDocxTable(token: Tokens.Table): Table {
  const headerRow = new TableRow({
    tableHeader: true,
    children: token.header.map((cell) => new TableCell({
      width: { size: 100 / token.header.length, type: WidthType.PERCENTAGE },
      shading: { type: ShadingType.CLEAR, fill: 'E8EAF6' },
      children: [new Paragraph({ children: inlineTokensToRuns(cell.tokens, true) })],
    })),
  });

  const bodyRows = token.rows.map((row) => new TableRow({
    children: row.map((cell) => new TableCell({
      width: { size: 100 / row.length, type: WidthType.PERCENTAGE },
      children: [new Paragraph({ children: inlineTokensToRuns(cell.tokens) })],
    })),
  }));

  return new Table({ width: { size: 100, type: WidthType.PERCENTAGE }, borders: TABLE_BORDERS, rows: [headerRow, ...bodyRows] });
}

function markdownTokensToDocxBlocks(tokens: Tokens.Generic[]): (Paragraph | Table)[] {
  const blocks: (Paragraph | Table)[] = [];

  for (const token of tokens) {
    switch (token.type) {
      case 'heading': {
        const heading = token as Tokens.Heading;
        blocks.push(new Paragraph({
          heading: HEADING_LEVEL_MAP[heading.depth] ?? HeadingLevel.HEADING_6,
          spacing: { before: 240, after: 120 },
          children: inlineTokensToRuns(heading.tokens),
        }));
        break;
      }
      case 'paragraph': {
        const paragraph = token as Tokens.Paragraph;
        blocks.push(new Paragraph({ spacing: { after: 120 }, children: inlineTokensToRuns(paragraph.tokens) }));
        break;
      }
      case 'list': {
        const list = token as Tokens.List;
        list.items.forEach((item) => {
          blocks.push(new Paragraph({
            bullet: list.ordered ? undefined : { level: 0 },
            numbering: list.ordered ? { reference: 'default-numbering', level: 0 } : undefined,
            spacing: { after: 60 },
            children: inlineTokensToRuns(item.tokens),
          }));
        });
        break;
      }
      case 'table': {
        blocks.push(markdownTableToDocxTable(token as Tokens.Table));
        blocks.push(new Paragraph({ text: '', spacing: { after: 160 } }));
        break;
      }
      case 'hr': {
        blocks.push(new Paragraph({ border: { bottom: { style: BorderStyle.SINGLE, size: 6, color: 'CCCCCC' } }, spacing: { after: 160 } }));
        break;
      }
      case 'blockquote': {
        const quote = token as Tokens.Blockquote;
        const inner = markdownTokensToDocxBlocks(quote.tokens);
        inner.forEach((b) => { if (b instanceof Paragraph) blocks.push(b); });
        break;
      }
      case 'space':
        break;
      default:
        if ('text' in token && typeof (token as any).text === 'string' && (token as any).text.trim()) {
          blocks.push(new Paragraph({ text: (token as any).text }));
        }
    }
  }

  return blocks;
}

export async function downloadReportAsDocx(markdown: string, fileName: string): Promise<void> {
  const tokens = marked.lexer(markdown || '');
  const children = markdownTokensToDocxBlocks(tokens as Tokens.Generic[]);

  const doc = new Document({
    numbering: { config: [{ reference: 'default-numbering', levels: [{ level: 0, format: 'decimal', text: '%1.', alignment: AlignmentType.START }] }] },
    sections: [{ properties: {}, children: children.length > 0 ? children : [new Paragraph('')] }],
  });

  const blob = await Packer.toBlob(doc);
  saveAs(blob, fileName.endsWith('.docx') ? fileName : `${fileName}.docx`);
}

const PDF_MARGIN = 48;
const PDF_PAGE_WIDTH = 595.28; // A4, pt
const PDF_PAGE_HEIGHT = 841.89;
const PDF_CONTENT_WIDTH = PDF_PAGE_WIDTH - PDF_MARGIN * 2;

function pdfInlineText(tokens: Tokens.Generic[] | undefined): string {
  if (!tokens) return '';
  return tokens.map((t) => ('text' in t ? (t as any).text : (t as any).raw ?? '')).join('');
}

export async function downloadReportAsPdf(markdown: string, fileName: string): Promise<void> {
  const tokens = marked.lexer(markdown || '') as Tokens.Generic[];
  const doc = new jsPDF({ unit: 'pt', format: 'a4' });
  let y = PDF_MARGIN;

  const ensureSpace = (needed: number) => {
    if (y + needed > PDF_PAGE_HEIGHT - PDF_MARGIN) {
      doc.addPage();
      y = PDF_MARGIN;
    }
  };

  const writeParagraph = (text: string, fontSize: number, style: 'normal' | 'bold' = 'normal', extraGap = 10) => {
    doc.setFont('helvetica', style);
    doc.setFontSize(fontSize);
    const lines = doc.splitTextToSize(text, PDF_CONTENT_WIDTH) as string[];
    for (const line of lines) {
      ensureSpace(fontSize + 4);
      doc.text(line, PDF_MARGIN, y);
      y += fontSize + 4;
    }
    y += extraGap;
  };

  const HEADING_SIZE: Record<number, number> = { 1: 20, 2: 17, 3: 15, 4: 13, 5: 12, 6: 11 };

  const renderTable = (token: Tokens.Table) => {
    const colCount = token.header.length;
    const colWidth = PDF_CONTENT_WIDTH / colCount;
    const rowHeight = 20;

    const drawRow = (cells: string[], bold: boolean, fillHeader: boolean) => {
      ensureSpace(rowHeight);
      let x = PDF_MARGIN;
      doc.setFont('helvetica', bold ? 'bold' : 'normal');
      doc.setFontSize(9);
      for (let i = 0; i < colCount; i++) {
        if (fillHeader) {
          doc.setFillColor(232, 234, 246);
          doc.rect(x, y - 13, colWidth, rowHeight, 'F');
        }
        doc.setDrawColor(204, 204, 204);
        doc.rect(x, y - 13, colWidth, rowHeight);
        const cellText = doc.splitTextToSize(cells[i] ?? '', colWidth - 8) as string[];
        doc.text(cellText[0] ?? '', x + 4, y);
        x += colWidth;
      }
      y += rowHeight;
    };

    drawRow(token.header.map((c) => pdfInlineText(c.tokens)), true, true);
    for (const row of token.rows) {
      drawRow(row.map((c) => pdfInlineText(c.tokens)), false, false);
    }
    y += 12;
  };

  for (const token of tokens) {
    switch (token.type) {
      case 'heading': {
        const heading = token as Tokens.Heading;
        writeParagraph(pdfInlineText(heading.tokens), HEADING_SIZE[heading.depth] ?? 11, 'bold', 8);
        break;
      }
      case 'paragraph':
        writeParagraph(pdfInlineText((token as Tokens.Paragraph).tokens), 11, 'normal', 8);
        break;
      case 'list': {
        const list = token as Tokens.List;
        list.items.forEach((item, idx) => {
          const prefix = list.ordered ? `${idx + 1}. ` : '- ';
          writeParagraph(prefix + pdfInlineText(item.tokens), 11, 'normal', 4);
        });
        y += 6;
        break;
      }
      case 'table':
        renderTable(token as Tokens.Table);
        break;
      case 'hr':
        ensureSpace(16);
        doc.setDrawColor(204, 204, 204);
        doc.line(PDF_MARGIN, y, PDF_PAGE_WIDTH - PDF_MARGIN, y);
        y += 16;
        break;
      case 'blockquote':
        writeParagraph(pdfInlineText((token as Tokens.Blockquote).tokens), 11, 'normal', 8);
        break;
      case 'space':
        break;
      default:
        break;
    }
  }

  doc.save(fileName.endsWith('.pdf') ? fileName : `${fileName}.pdf`);
}
