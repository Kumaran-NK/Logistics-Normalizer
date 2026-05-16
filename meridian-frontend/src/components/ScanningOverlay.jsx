import React from 'react'

export default function ScanningOverlay() {
  return (
    <div className="absolute inset-0 z-10 overflow-hidden bg-slate-900/20 backdrop-blur-[1px]">
      <div className="absolute h-1 w-full bg-blue-500 shadow-[0_0_15px_rgba(59,130,246,0.8)] animate-scan" />
      <div className="flex h-full items-center justify-center">
        <div className="rounded-full bg-white/90 px-4 py-2 text-sm font-bold text-blue-600 shadow-xl">
          AI Neural Processing...
        </div>
      </div>
    </div>
  )
}