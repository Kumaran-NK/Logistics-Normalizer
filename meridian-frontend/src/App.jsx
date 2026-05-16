import React, { useState, useEffect } from 'react'
import Sidebar from './components/SideBar'
import Workbench from './components/Workbench'
import Breadcrumbs from './components/Breadcrumbs'
import UploadModal from './components/UploadModal'
import HistoryView from './components/HistoryView'
import SettingsView from './components/SettingsView'

export default function App() {
  const [activeView, setActiveView] = useState('shipments')
  const [showUpload, setShowUpload] = useState(false)
  const [currentDocument, setCurrentDocument] = useState(null)
  const [isProcessing, setIsProcessing] = useState(false)
  const [processingStage, setProcessingStage] = useState('') // '', 'Uploading', 'Parsing Layout', 'Normalizing Data'
  const [progress, setProgress] = useState(0)
  const [extractedData, setExtractedData] = useState(null)
  const [processingError, setProcessingError] = useState(null)
  const [documentId, setDocumentId] = useState(null)

  const breadcrumbPath = currentDocument
    ? ['Shipments', `Batch #${currentDocument.batchId || '492'}`, currentDocument.fileName || 'document.pdf']
    : ['Shipments']

  useEffect(() => {
    let timer;
    if (isProcessing) {
      if (processingStage === 'Uploading') {
        setProgress(20);
        timer = setTimeout(() => setProcessingStage('Parsing Layout'), 1000);
      } else if (processingStage === 'Parsing Layout') {
        setProgress(50);
        timer = setTimeout(() => setProcessingStage('Normalizing Data'), 1500);
      } else if (processingStage === 'Normalizing Data') {
        setProgress(80);
      }
    } else if (extractedData) {
      setProgress(100);
    } else {
      setProgress(0);
      setProcessingStage('');
    }
    return () => clearTimeout(timer);
  }, [isProcessing, processingStage, extractedData]);

  const handleFileUpload = async (file) => {
    const formData = new FormData()
    formData.append('file', file)

    setCurrentDocument({
      fileName: file.name,
      batchId: '492',
      fileUrl: URL.createObjectURL(file)
    })
    setIsProcessing(true)
    setProcessingStage('Uploading')
    setExtractedData(null)
    setProcessingError(null)
    setDocumentId(null)

    try {
      const response = await fetch('/api/v1/documents/process', {
        method: 'POST',
        body: formData
      })
      const data = await response.json()

      if (!response.ok) {
        const errorMsg = data.message || data.error || `Server error (${response.status})`
        console.error('Processing failed:', errorMsg)
        setProcessingError(errorMsg)
        setExtractedData(null)
      } else {
        setExtractedData(data)
        setDocumentId(data.documentId || null)
        setProcessingError(null)
      }
    } catch (error) {
      console.error('Processing failed:', error)
      setProcessingError('Network error: Could not reach the server.')
      setExtractedData(null)
    } finally {
      setIsProcessing(false)
      setProcessingStage('')
    }
  }

  return (
    <div className="flex h-screen overflow-hidden text-slate-900 bg-slate-50">
      <Sidebar activeView={activeView} onNavigate={setActiveView} />

      <div className="flex-1 flex flex-col overflow-hidden relative">
        {/* Top Progress Bar */}
        {(isProcessing || progress > 0) && (
          <div className="absolute top-0 left-0 right-0 h-1 bg-slate-200 z-50">
            <div 
              className="h-full bg-blue-600 transition-all duration-500 ease-out"
              style={{ width: `${progress}%` }}
            />
          </div>
        )}

        {/* Header */}
        <header className="h-16 border-b border-slate-200 flex items-center justify-between px-6 bg-white">
          <div>
            <Breadcrumbs path={breadcrumbPath} />
          </div>
          <div className="flex items-center gap-4">
            {isProcessing && (
              <span className="text-sm font-medium text-blue-600 animate-pulse">
                {processingStage}...
              </span>
            )}
            <button
              onClick={() => setShowUpload(true)}
              className="bg-blue-600 hover:bg-blue-700 text-white px-4 py-2 rounded-lg text-sm font-medium transition-colors flex items-center gap-2"
            >
              <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M12 4v16m8-8H4" />
              </svg>
              New Document
            </button>
            <div className="w-8 h-8 rounded-full bg-blue-100 flex items-center justify-center text-sm font-semibold text-blue-700">
              Z
            </div>
          </div>
        </header>

        {/* Main Content */}
        <main className="flex-1 overflow-hidden">
          {activeView === 'history' ? (
            <HistoryView />
          ) : activeView === 'shipments' ? (
            <Workbench
              document={currentDocument}
              isProcessing={isProcessing}
              extractedData={extractedData}
              processingError={processingError}
              documentId={documentId}
            />
          ) : activeView === 'settings' ? (
            <SettingsView />
          ) : (
            <div className="h-full flex items-center justify-center text-slate-400 bg-slate-50">
              {activeView.charAt(0).toUpperCase() + activeView.slice(1)} component not implemented yet.
            </div>
          )}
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