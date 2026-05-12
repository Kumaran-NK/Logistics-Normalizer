import React from 'react'
import PdfViewer from './PdfViewer'
import DataEditor from './DataEditor'

export default function Workbench({ document, isProcessing, extractedData, processingError }) {
  if (!document) {
    return (
      <div className="h-full flex items-center justify-center">
        <div className="text-center">
          <div className="w-24 h-24 mx-auto mb-6 rounded-full bg-white/5 flex items-center justify-center">
            <svg className="w-12 h-12 text-slate-medium" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={1.5} d="M7 16a4 4 0 01-.88-7.903A5 5 0 1115.9 6L16 6a5 5 0 011 9.9M15 13l-3-3m0 0l-3 3m3-3v12" />
            </svg>
          </div>
          <h2 className="text-xl font-semibold mb-2">No Document Selected</h2>
          <p className="text-slate-medium max-w-md">
            Upload a shipping document (Bill of Lading, Commercial Invoice, Packing List) to begin AI-powered normalization.
          </p>
          <p className="text-xs text-slate-medium mt-4">Supports PDF, PNG, JPG up to 15MB</p>
        </div>
      </div>
    )
  }

  return (
    <div className="h-full flex">
      {/* Left: PDF Viewer */}
      <div className="flex-1 border-r border-white/10">
        <PdfViewer document={document} isProcessing={isProcessing} extractedData={extractedData} />
      </div>

      {/* Right: Data Editor */}
      <div className="w-[480px]">
        <DataEditor extractedData={extractedData} isProcessing={isProcessing} processingError={processingError} />
      </div>
    </div>
  )
}