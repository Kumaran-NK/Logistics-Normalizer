import React from 'react'
import ScanningOverlay from './ScanningOverlay'

export default function PdfViewer({ document, isProcessing, extractedData }) {
  return (
    <div className="h-full flex flex-col">
      {/* Toolbar */}
      <div className="h-12 border-b border-white/10 flex items-center justify-between px-4 bg-navy-800/50">
        <div className="flex items-center gap-3">
          <span className="text-sm font-medium text-white truncate max-w-[300px]">
            {document.fileName}
          </span>
          {isProcessing && (
            <span className="flex items-center gap-1.5 text-xs text-action-blue pulse">
              <span className="w-2 h-2 rounded-full bg-action-blue"></span>
              Processing...
            </span>
          )}
          {extractedData && !isProcessing && (
            <span className="flex items-center gap-1.5 text-xs text-emerald-success">
              <span className="w-2 h-2 rounded-full bg-emerald-success"></span>
              Completed
            </span>
          )}
          {!extractedData && !isProcessing && document.fileUrl && (
            <span className="flex items-center gap-1.5 text-xs text-slate-medium">
              <span className="w-2 h-2 rounded-full bg-slate-medium"></span>
              Ready
            </span>
          )}
        </div>
        <div className="flex items-center gap-2">
          <button className="p-1.5 rounded hover:bg-white/10 text-slate-medium hover:text-white transition-colors">
            <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M21 21l-6-6m2-5a7 7 0 11-14 0 7 7 0 0114 0z" />
            </svg>
          </button>
          <button className="p-1.5 rounded hover:bg-white/10 text-slate-medium hover:text-white transition-colors">
            <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 8V4m0 0h4M4 4l5 5m11-1V4m0 0h-4m4 0l-5 5M4 16v4m0 0h4m-4 0l5-5m11 5l-5-5m5 5v-4m0 4h-4" />
            </svg>
          </button>
        </div>
      </div>

      {/* Document View */}
      <div className="flex-1 relative overflow-auto bg-navy-800/30">
        {document.fileUrl && (
          <div className="relative">
            <img
              src={document.fileUrl}
              alt="Document"
              className="w-full object-contain"
              style={{ minHeight: '600px' }}
            />

            {/* Scanning Overlay */}
            {isProcessing && <ScanningOverlay />}

            {/* OCR Bounding Boxes (when data is extracted) */}
            {extractedData && !isProcessing && (
              <svg className="absolute inset-0 w-full h-full pointer-events-none">
                <rect
                  x="10%"
                  y="15%"
                  width="35%"
                  height="8%"
                  fill="none"
                  stroke="#2563EB"
                  strokeWidth="2"
                  strokeDasharray="4 2"
                  opacity="0.6"
                />
                <rect
                  x="10%"
                  y="30%"
                  width="30%"
                  height="6%"
                  fill="none"
                  stroke="#2563EB"
                  strokeWidth="2"
                  strokeDasharray="4 2"
                  opacity="0.6"
                />
                <rect
                  x="60%"
                  y="45%"
                  width="30%"
                  height="6%"
                  fill="none"
                  stroke="#2563EB"
                  strokeWidth="2"
                  strokeDasharray="4 2"
                  opacity="0.6"
                />
              </svg>
            )}
          </div>
        )}
      </div>

      {/* Status Bar */}
      <div className="h-8 border-t border-white/10 flex items-center justify-between px-4 text-xs text-slate-medium bg-navy-800/50">
        <span>Page 1 of 1</span>
        <span>{document.fileName}</span>
        <span>150%</span>
      </div>
    </div>
  )
}