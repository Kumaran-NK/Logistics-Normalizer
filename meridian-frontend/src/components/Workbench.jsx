import React, { useState } from 'react'
import PdfViewer from './PdfViewer'
import DataEditor from './DataEditor'
import { FileScan } from 'lucide-react'

export default function Workbench({ document, isProcessing, extractedData, processingError, documentId }) {
  const [activeBbox, setActiveBbox] = useState(null);
  if (!document) {
    return (
      <div className="h-full flex items-center justify-center bg-slate-50">
        <div className="text-center">
          <div className="w-24 h-24 mx-auto mb-6 rounded-full bg-slate-200 flex items-center justify-center">
            <FileScan className="w-12 h-12 text-slate-400" />
          </div>
          <h2 className="text-xl font-semibold mb-2 text-slate-800">No Document Selected</h2>
          <p className="text-slate-500 max-w-md">
            Upload a shipping document (Bill of Lading, Commercial Invoice, Packing List) to begin AI-powered normalization.
          </p>
          <p className="text-xs text-slate-400 mt-4">Supports PDF, PNG, JPG up to 15MB</p>
        </div>
      </div>
    )
  }

  return (
    <div className="h-full grid grid-cols-2 bg-slate-50">
      {/* Left: PDF Viewer */}
      <div className="border-r border-slate-200 flex flex-col h-full overflow-hidden relative">
        <PdfViewer document={document} isProcessing={isProcessing} extractedData={extractedData} activeBbox={activeBbox} />
      </div>

      {/* Right: Data Editor */}
      <div className="flex flex-col h-full overflow-hidden">
        <DataEditor extractedData={extractedData} isProcessing={isProcessing} processingError={processingError} documentId={documentId} setActiveBbox={setActiveBbox} />
      </div>
    </div>
  )
}