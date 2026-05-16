import React, { useState, useRef, useEffect, useCallback } from 'react';
import ScanningOverlay from './ScanningOverlay';
import { ZoomIn, ZoomOut } from 'lucide-react';
import { Document, Page, pdfjs } from 'react-pdf';

// Initialize PDF.js worker
pdfjs.GlobalWorkerOptions.workerSrc = `//unpkg.com/pdfjs-dist@${pdfjs.version}/build/pdf.worker.min.mjs`;

import 'react-pdf/dist/Page/AnnotationLayer.css';
import 'react-pdf/dist/Page/TextLayer.css';

export default function PdfViewer({ document, isProcessing, extractedData, activeBbox }) {
  const [numPages, setNumPages] = useState(null);
  const [scale, setScale] = useState(1.5); // Default to 150%
  const containerRef = useRef(null);
  const pageRef = useRef(null);        // ref to the rendered Page wrapper
  const activeBboxRef = useRef(null);   // ref to the active highlight overlay

  function onDocumentLoadSuccess({ numPages }) {
    setNumPages(numPages);
  }

  // Determine current page from activeBbox
  const currentPage = activeBbox?.page || 1;

  // Extract all bounding boxes for the heatmap — only those on the current page
  const allBboxes = [];
  if (extractedData && !isProcessing) {
    Object.entries(extractedData).forEach(([key, field]) => {
      if (key !== 'lineItems' && key !== 'confidence' && key !== 'documentId' && field?.bbox) {
        const bboxPage = field.bbox.page || 1;
        if (bboxPage === currentPage) {
          allBboxes.push({ id: key, ...field });
        }
      }
    });
    if (extractedData.lineItems && Array.isArray(extractedData.lineItems)) {
      extractedData.lineItems.forEach((item, i) => {
        if (item.description?.bbox && (item.description.bbox.page || 1) === currentPage)
          allBboxes.push({ id: `item_${i}_desc`, ...item.description });
        if (item.quantity?.bbox && (item.quantity.bbox.page || 1) === currentPage)
          allBboxes.push({ id: `item_${i}_qty`, ...item.quantity });
        if (item.weightKg?.bbox && (item.weightKg.bbox.page || 1) === currentPage)
          allBboxes.push({ id: `item_${i}_weight`, ...item.weightKg });
        if (item.value?.bbox && (item.value.bbox.page || 1) === currentPage)
          allBboxes.push({ id: `item_${i}_value`, ...item.value });
      });
    }
  }

  // Scroll-into-view: wait for the active overlay to mount, then use scrollIntoView
  // This is more reliable than computing offsets manually because react-pdf's
  // <Page> and <Document> wrappers add their own margins/padding.
  useEffect(() => {
    if (!activeBbox || !containerRef.current) return;

    // Use a small delay to give react-pdf time to render/reflow the page
    const timer = setTimeout(() => {
      if (activeBboxRef.current) {
        activeBboxRef.current.scrollIntoView({
          behavior: 'smooth',
          block: 'center',
          inline: 'center',
        });
      }
    }, 100);

    return () => clearTimeout(timer);
  }, [activeBbox]);

  return (
    <div className="h-full flex flex-col">
      {/* Toolbar */}
      <div className="h-12 border-b border-slate-200 flex items-center justify-between px-4 bg-slate-100 flex-shrink-0">
        <div className="flex items-center gap-3">
          <span className="text-sm font-medium text-slate-800 truncate max-w-[300px]">
            {document.fileName}
          </span>
          {isProcessing && (
            <span className="flex items-center gap-1.5 text-xs text-blue-600 pulse">
              <span className="w-2 h-2 rounded-full bg-blue-600"></span>
              Processing...
            </span>
          )}
          {extractedData && !isProcessing && (
            <span className="flex items-center gap-1.5 text-xs text-emerald-600">
              <span className="w-2 h-2 rounded-full bg-emerald-600"></span>
              Completed
            </span>
          )}
          {!extractedData && !isProcessing && document.fileUrl && (
            <span className="flex items-center gap-1.5 text-xs text-slate-500">
              <span className="w-2 h-2 rounded-full bg-slate-500"></span>
              Ready
            </span>
          )}
        </div>
        <div className="flex items-center gap-2">
          <button 
            onClick={() => setScale(s => Math.max(0.5, s - 0.25))}
            className="p-1.5 rounded hover:bg-slate-200 text-slate-500 hover:text-slate-800 transition-colors"
          >
            <ZoomOut className="w-4 h-4" />
          </button>
          <span className="text-xs text-slate-500 w-12 text-center">{Math.round(scale * 100)}%</span>
          <button 
            onClick={() => setScale(s => Math.min(3.0, s + 0.25))}
            className="p-1.5 rounded hover:bg-slate-200 text-slate-500 hover:text-slate-800 transition-colors"
          >
            <ZoomIn className="w-4 h-4" />
          </button>
        </div>
      </div>

      {/* Document View */}
      <div 
        ref={containerRef}
        className="flex-1 overflow-auto bg-slate-200/50 flex justify-center p-8 relative"
      >
        {document.fileUrl && (
          <div className="relative inline-block bg-white shadow-xl">
            {document.fileName?.toLowerCase().endsWith('.pdf') ? (
              <Document
                file={document.fileUrl}
                onLoadSuccess={onDocumentLoadSuccess}
                loading={
                  <div className="flex items-center justify-center p-12 text-slate-400">
                    Loading PDF...
                  </div>
                }
              >
                <div ref={pageRef} className="relative">
                  <Page 
                    pageNumber={currentPage} 
                    scale={scale} 
                    renderTextLayer={true}
                    renderAnnotationLayer={true}
                  />

                  {/* Heatmap Overlays — all rendered relative to this page wrapper */}
                  {allBboxes.map((field) => {
                    let colorClass = 'border-emerald-500/50 bg-emerald-500/10'; // High confidence
                    if (field.confidence < 0.90) colorClass = 'border-amber-500/80 bg-amber-500/20'; // Medium confidence
                    if (field.confidence < 0.70) colorClass = 'border-red-500/90 bg-red-500/30 shadow-[0_0_10px_rgba(239,68,68,0.3)]'; // Low confidence

                    return (
                      <div 
                        key={field.id}
                        className={`absolute border-[1.5px] transition-all duration-300 pointer-events-none z-40 rounded-sm ${colorClass}`}
                        style={{
                          left: `${field.bbox.x * scale}px`,
                          top: `${field.bbox.y * scale}px`,
                          width: `${field.bbox.width * scale}px`,
                          height: `${field.bbox.height * scale}px`,
                        }}
                      />
                    );
                  })}
                  
                  {/* Active Bounding Box Overlay */}
                  {activeBbox && !isProcessing && (
                    <div 
                      ref={activeBboxRef}
                      className="absolute border-[3px] border-blue-500 bg-blue-500/20 shadow-[0_0_20px_rgba(59,130,246,0.6)] transition-all duration-300 pointer-events-none z-50 rounded-sm animate-pulse"
                      style={{
                        left: `${activeBbox.x * scale}px`,
                        top: `${activeBbox.y * scale}px`,
                        width: `${activeBbox.width * scale}px`,
                        height: `${activeBbox.height * scale}px`,
                      }}
                    />
                  )}
                </div>
              </Document>
            ) : (
              <img
                src={document.fileUrl}
                alt="Document"
                className="max-w-none"
                style={{ transform: `scale(${scale})`, transformOrigin: 'top left' }}
              />
            )}

            {/* Scanning Overlay */}
            {isProcessing && <ScanningOverlay />}
          </div>
        )}
      </div>

      {/* Status Bar */}
      <div className="h-8 border-t border-slate-200 flex items-center justify-between px-4 text-xs text-slate-500 bg-slate-100 flex-shrink-0">
        <span>Page {currentPage} of {numPages || 1}</span>
        <span>{document.fileName}</span>
        <span>Validation Firewall Active</span>
      </div>
    </div>
  );
}