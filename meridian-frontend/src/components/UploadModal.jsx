import React, { useState, useRef } from 'react'

export default function UploadModal({ onClose, onUpload }) {
  const [dragActive, setDragActive] = useState(false)
  const [selectedFile, setSelectedFile] = useState(null)
  const fileInputRef = useRef(null)

  const handleDrag = (e) => {
    e.preventDefault()
    e.stopPropagation()
    if (e.type === 'dragenter' || e.type === 'dragover') {
      setDragActive(true)
    } else if (e.type === 'dragleave') {
      setDragActive(false)
    }
  }

  const handleDrop = (e) => {
    e.preventDefault()
    e.stopPropagation()
    setDragActive(false)
    if (e.dataTransfer.files && e.dataTransfer.files[0]) {
      setSelectedFile(e.dataTransfer.files[0])
    }
  }

  const handleFileSelect = (e) => {
    if (e.target.files && e.target.files[0]) {
      setSelectedFile(e.target.files[0])
    }
  }

  const handleUpload = () => {
    if (selectedFile) {
      onUpload(selectedFile)
      onClose()
    }
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 backdrop-blur-sm">
      <div className="w-full max-w-lg glass-card p-8 slide-in">
        <div className="flex items-center justify-between mb-6">
          <h2 className="text-lg font-semibold">Upload Document</h2>
          <button
            onClick={onClose}
            className="p-1 rounded hover:bg-white/10 text-slate-medium hover:text-white transition-colors"
          >
            <svg className="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M6 18L18 6M6 6l12 12" />
            </svg>
          </button>
        </div>

        {/* Drop Zone */}
        <div
          className={`border-2 border-dashed rounded-xl p-12 text-center transition-colors cursor-pointer ${
            dragActive
              ? 'border-action-blue bg-action-blue/10'
              : 'border-white/20 hover:border-white/30 bg-white/5'
          }`}
          onDragEnter={handleDrag}
          onDragLeave={handleDrag}
          onDragOver={handleDrag}
          onDrop={handleDrop}
          onClick={() => fileInputRef.current?.click()}
        >
          <input
            ref={fileInputRef}
            type="file"
            accept=".pdf,.png,.jpg,.jpeg"
            onChange={handleFileSelect}
            className="hidden"
          />

          {selectedFile ? (
            <div className="text-center">
              <svg className="w-12 h-12 mx-auto mb-3 text-emerald-success" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M9 12l2 2 4-4m6 2a9 9 0 11-18 0 9 9 0 0118 0z" />
              </svg>
              <p className="text-white font-medium">{selectedFile.name}</p>
              <p className="text-xs text-slate-medium mt-1">
                {Math.round(selectedFile.size / 1024)} KB
              </p>
              <button
                onClick={(e) => { e.stopPropagation(); setSelectedFile(null); }}
                className="mt-2 text-xs text-red-400 hover:text-red-300 transition-colors"
              >
                Remove
              </button>
            </div>
          ) : (
            <>
              <svg className="w-12 h-12 mx-auto mb-3 text-slate-medium" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={1.5} d="M7 16a4 4 0 01-.88-7.903A5 5 0 1115.9 6L16 6a5 5 0 011 9.9M15 13l-3-3m0 0l-3 3m3-3v12" />
              </svg>
              <p className="text-white font-medium mb-1">Drop your file here</p>
              <p className="text-xs text-slate-medium">PDF, PNG, or JPG • Max 15MB</p>
            </>
          )}
        </div>

        {/* Document Type Selection */}
        <div className="mt-4 grid grid-cols-3 gap-2">
          {['Bill of Lading', 'Invoice', 'Packing List'].map((type) => (
            <button
              key={type}
              className="px-3 py-2 text-xs rounded-lg border border-white/10 hover:border-white/20 text-slate-medium hover:text-white transition-colors"
            >
              {type}
            </button>
          ))}
        </div>

        {/* Actions */}
        <div className="mt-6 flex gap-3">
          <button
            onClick={onClose}
            className="flex-1 px-4 py-2.5 rounded-lg border border-white/10 text-sm text-slate-medium hover:bg-white/5 transition-colors"
          >
            Cancel
          </button>
          <button
            onClick={handleUpload}
            disabled={!selectedFile}
            className={`flex-1 px-4 py-2.5 rounded-lg text-sm font-medium transition-colors ${
              selectedFile
                ? 'bg-action-blue hover:bg-action-hover text-white cursor-pointer'
                : 'bg-white/5 text-slate-medium cursor-not-allowed'
            }`}
          >
            Process Document
          </button>
        </div>
      </div>
    </div>
  )
}