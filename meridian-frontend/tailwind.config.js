/** @type {import('tailwindcss').Config} */
export default {
  content: [
    "./index.html",
    "./src/**/*.{js,ts,jsx,tsx}",
  ],
  theme: {
    extend: {
      colors: {
        navy: {
          900: '#0F172A',
          800: '#1E293B',
          700: '#334155',
        },
        action: {
          blue: '#2563EB',
          hover: '#1D4ED8',
        },
        emerald: {
          success: '#10B981',
        },
        slate: {
          light: '#F1F5F9',
          medium: '#CBD5E1',
        }
      },
      fontFamily: {
        sans: ['Inter', 'system-ui', 'sans-serif'],
      },
      keyframes: {
        scan: {
          '0%': { top: '0%', opacity: 0 },
          '50%': { opacity: 1 },
          '100%': { top: '100%', opacity: 0 },
        }
      },
      animation: {
        scan: 'scan 2.5s ease-in-out infinite',
      }
    },
  },
  plugins: [],
}