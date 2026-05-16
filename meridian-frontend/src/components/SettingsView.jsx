import React, { useState, useEffect } from 'react'
import { FileSpreadsheet, Save, FolderOpen, Check, AlertCircle } from 'lucide-react'

export default function SettingsView() {
  const [excelPath, setExcelPath] = useState('')
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [message, setMessage] = useState(null) // { type: 'success'|'error', text: '' }

  useEffect(() => {
    fetch('/api/v1/config/excel-path')
      .then(res => res.json())
      .then(data => {
        setExcelPath(data.path || '')
        setLoading(false)
      })
      .catch(err => {
        console.error('Failed to fetch excel path:', err)
        setLoading(false)
      })
  }, [])

  const handleSave = async () => {
    setSaving(true)
    setMessage(null)
    try {
      const res = await fetch('/api/v1/config/excel-path', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ path: excelPath })
      })
      const data = await res.json()
      setExcelPath(data.path)
      setMessage({ type: 'success', text: 'Excel path updated successfully!' })
    } catch (err) {
      console.error('Failed to save excel path:', err)
      setMessage({ type: 'error', text: 'Failed to save configuration.' })
    } finally {
      setSaving(false)
    }
  }

  if (loading) {
    return (
      <div className="h-full flex items-center justify-center bg-slate-50">
        <div className="flex items-center gap-3 text-slate-500">
          <div className="w-5 h-5 border-2 border-slate-300 border-t-blue-500 rounded-full animate-spin"></div>
          Loading settings...
        </div>
      </div>
    )
  }

  return (
    <div className="h-full flex flex-col bg-slate-50 p-6">
      <div className="bg-white rounded-lg border border-slate-200 shadow-sm max-w-2xl mx-auto w-full">
        <div className="border-b border-slate-200 px-6 py-4">
          <h2 className="text-xl font-bold text-slate-800 flex items-center gap-2">
            <FileSpreadsheet className="w-6 h-6 text-emerald-500" />
            Excel Automation Settings
          </h2>
          <p className="text-sm text-slate-500 mt-1">
            Configure the path where the Python automation script should save the extracted data.
          </p>
        </div>
        
        <div className="p-6 space-y-6">
          <div className="space-y-2">
            <label className="text-sm font-medium text-slate-700 block">
              Local Excel File Path
            </label>
            <div className="relative">
              <input
                type="text"
                value={excelPath}
                onChange={(e) => setExcelPath(e.target.value)}
                placeholder="C:\Meridian\logistics_tracker.xlsx"
                className="w-full pl-4 pr-10 py-2.5 text-sm border border-slate-200 rounded-md focus:outline-none focus:ring-2 focus:ring-blue-500 focus:border-transparent text-slate-700 bg-slate-50"
              />
              <FolderOpen className="w-5 h-5 text-slate-400 absolute right-3 top-1/2 -translate-y-1/2 pointer-events-none" />
            </div>
            <p className="text-xs text-slate-400">
              If the file does not exist, it will be created automatically. If it exists, new rows will be appended.
            </p>
          </div>

          {message && (
            <div className={`p-3 rounded-md text-sm flex items-start gap-2 ${
              message.type === 'success' ? 'bg-emerald-50 border border-emerald-200 text-emerald-700' : 'bg-red-50 border border-red-200 text-red-700'
            }`}>
              {message.type === 'success' ? <Check className="w-4 h-4 mt-0.5" /> : <AlertCircle className="w-4 h-4 mt-0.5" />}
              <span>{message.text}</span>
            </div>
          )}

          <div className="pt-4 border-t border-slate-100 flex justify-end">
            <button
              onClick={handleSave}
              disabled={saving}
              className="bg-blue-600 hover:bg-blue-700 text-white px-4 py-2 rounded-lg text-sm font-medium transition-colors flex items-center gap-2 disabled:opacity-50"
            >
              {saving ? (
                <>
                  <div className="w-4 h-4 border-2 border-white border-t-transparent rounded-full animate-spin" />
                  Saving...
                </>
              ) : (
                <>
                  <Save className="w-4 h-4" />
                  Save Configuration
                </>
              )}
            </button>
          </div>
        </div>
      </div>
      
      <div className="max-w-2xl mx-auto w-full mt-6 bg-slate-100 p-4 rounded-lg border border-slate-200">
        <h3 className="text-sm font-semibold text-slate-700 mb-2">How to use:</h3>
        <ul className="text-xs text-slate-600 space-y-1 list-disc list-inside">
          <li>Ensure the Python script is running in your terminal (`python meridian_excel_sync.py`).</li>
          <li>It will poll the backend every 10 seconds and read this path.</li>
          <li>If you change the path here, the Python script will automatically switch to the new file on its next poll.</li>
        </ul>
      </div>
    </div>
  )
}
