import React, { useState } from 'react'
import Sidebar from './components/SideBar'
import Workbench from './components/Workbench'
import Breadcrumbs from './components/Breadcrumbs'
import UploadModal from './components/UploadModal'

export default function App() {
  const [activeView, setActiveView] = useState('shipments')
  const [showUpload, setShowUpload] = useState(false)
  const [currentDocument, setCurrentDocument] = useState(null)
  const [isProcessing, setIsProcessing] = useState(false)
  const [extractedData, setExtractedData] = useState(null)
  const [processingError, setProcessingError] = useState(null)

  const breadcrumbPath = currentDocument
    ? ['Shipments', `Batch #${currentDocument.batchId || '492'}`, currentDocument.fileName || 'document.pdf']
    : ['Shipments']

  const handleFileUpload = async (file) => {
    const formData = new FormData()
    formData.append('file', file)

    setCurrentDocument({
      fileName: file.name,
      batchId: '492',
      fileUrl: URL.createObjectURL(file)
    })
    setIsProcessing(true)
    setExtractedData(null)
    setProcessingError(null)

    try {
      const response = await fetch('/api/v1/documents/process', {
        method: 'POST',
        body: formData
      })
      const data = await response.json()

      if (!response.ok) {
        // Backend returned an error (422, 500, etc.)
        const errorMsg = data.message || data.error || `Server error (${response.status})`
        console.error('Processing failed:', errorMsg)
        setProcessingError(errorMsg)
        setExtractedData(null)
      } else {
        setExtractedData(data)
        setProcessingError(null)
      }
    } catch (error) {
      console.error('Processing failed:', error)
      setProcessingError('Network error: Could not reach the server. Make sure the backend is running on port 8080.')
      setExtractedData(null)
    } finally {
      setIsProcessing(false)
    }
  }

  return (
    <div className="flex h-screen overflow-hidden">
      <Sidebar activeView={activeView} onNavigate={setActiveView} />

      <div className="flex-1 flex flex-col overflow-hidden">
        {/* Header */}
        <header className="h-16 border-b border-white/10 flex items-center justify-between px-6 bg-navy-900/80 backdrop-blur-sm">
          <div>
            <Breadcrumbs path={breadcrumbPath} />
          </div>
          <div className="flex items-center gap-4">
            <button
              onClick={() => setShowUpload(true)}
              className="bg-action-blue hover:bg-action-hover text-white px-4 py-2 rounded-lg text-sm font-medium transition-colors flex items-center gap-2"
            >
              <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M12 4v16m8-8H4" />
              </svg>
              New Document
            </button>
            <div className="w-8 h-8 rounded-full bg-action-blue flex items-center justify-center text-sm font-semibold">
              Z
            </div>
          </div>
        </header>

        {/* Main Content */}
        <main className="flex-1 overflow-hidden">
          <Workbench
            document={currentDocument}
            isProcessing={isProcessing}
            extractedData={extractedData}
            processingError={processingError}
          />
        </main>
      </div>

      {showUpload && (
        <UploadModal
          onClose={() => setShowUpload(false)}
          onUpload={handleFileUpload}
        />
      )}
    </div>
  )
}