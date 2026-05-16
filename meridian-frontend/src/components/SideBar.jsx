import React, { useState, useEffect } from 'react'
import { Package, Layers, Link as LinkIcon, Settings, Clock } from 'lucide-react'

const navItems = [
  { id: 'shipments', label: 'Shipments', icon: <Package className="w-5 h-5" /> },
  { id: 'history', label: 'Processing History', icon: <Clock className="w-5 h-5" /> },
  { id: 'batch', label: 'Batch Processing', icon: <Layers className="w-5 h-5" /> },
  { id: 'integrations', label: 'ERP Integrations', icon: <LinkIcon className="w-5 h-5" /> },
  { id: 'settings', label: 'Settings', icon: <Settings className="w-5 h-5" /> }
]

export default function SideBar({ activeView, onNavigate }) {
  const [docCount, setDocCount] = useState(0);

  useEffect(() => {
    // Fetch real usage (document count) from our backend
    fetch('/api/v1/documents/history')
      .then(res => res.json())
      .then(data => setDocCount(data.length))
      .catch(err => console.error(err));
  }, []);

  return (
    <aside className="w-64 bg-slate-950 border-r border-slate-800 flex flex-col text-slate-300">
      {/* Logo */}
      <div className="h-16 border-b border-slate-800 flex items-center px-6">
        <div className="flex items-center gap-3">
          <div className="w-8 h-8 rounded-lg bg-blue-600 flex items-center justify-center">
            <svg className="w-5 h-5 text-white" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M13 10V3L4 14h7v7l9-11h-7z" />
            </svg>
          </div>
          <span className="text-lg font-bold tracking-tight text-white">Meridian</span>
        </div>
      </div>

      {/* Navigation */}
      <nav className="flex-1 py-4">
        {navItems.map((item) => (
          <button
            key={item.id}
            onClick={() => onNavigate(item.id)}
            className={`w-full flex items-center gap-3 px-6 py-3 text-sm font-medium transition-colors ${
              activeView === item.id
                ? 'text-blue-400 bg-slate-900 border-r-2 border-blue-500'
                : 'text-slate-400 hover:text-slate-100 hover:bg-slate-900/50'
            }`}
          >
            {item.icon}
            {item.label}
          </button>
        ))}
      </nav>

      {/* Footer */}
      <div className="p-4 border-t border-slate-800">
        <div className="bg-slate-900 border border-slate-800 p-3 rounded-lg">
          <div className="flex items-center justify-between mb-2">
            <span className="text-xs text-slate-400">Local DB Usage</span>
            <span className="text-xs text-emerald-500">Active</span>
          </div>
          <div className="w-full h-1.5 bg-slate-800 rounded-full overflow-hidden">
            <div className="h-full bg-blue-500 rounded-full" style={{ width: `${Math.min((docCount / 1000) * 100, 100)}%` }}></div>
          </div>
          <div className="mt-2 text-xs text-slate-400">{docCount} / 1,000 documents</div>
        </div>
      </div>
    </aside>
  )
}